# Fe 本地版（Local-only）— README-LOCAL

> **用途声明：本工具按作者声明仅供学习交流、复习核对使用，不要用于正式考试作弊。**
> 本文件只记录“如何把官方 2.3.6 改成本地版”的盘点与改动方案，不提供考试作弊的操作指南。


## 发布规则（每次出包必做）

- 每次出包递增版本号：`app/build.gradle.kts` 的 `versionName` 补丁号 +1
  （如 2.3.7-local → 2.3.8-local），`versionCode` +1。
- 同步更新 `scripts/architecture/check_compatibility.py` 里锁定的
  versionName/versionCode 字符串，以及关于页等硬编码版本文案；
  诊断包 environment 与关于页的动态版本显示以 PackageInfo 为准，会自动跟随。
- 当前版本：2.3.10-local / versionCode 34（2026-12-19，官方作业集格式+依赖回退 2.3.7 组）。

## 0. 状态总览（请先读这段）

- **底子**：`laststudio/Fuck_ets100` 分支 `archive/source-2.3.6`，commit
  `4365becb9b4de4be86e2dcbfe62a48ab7eb082f4`，已拉取到 `~/workspace/fe-local/`。
  未做任何 GitHub push，未创建新仓库，未登录任何账号，未写入任何 keystore / token / 私钥。
- **版本（已核实）**：`app/build.gradle.kts`：`versionName = "2.3.6-local"`，
  `versionCode = 30`，`applicationId / namespace = "com.shuaiqiu.fuckets100"`，
  `compileSdk = 37`，`targetSdk = 37`，`minSdk = 26`。
- **模块**：`settings.gradle.kts` 共 18 个模块：`:app`、`:core:common|model|designsystem|settings|platform|navigation`、
  `:data:content|account|ets100`、`:feature:home|settings|activation|read|account|shared|onboarding`、
  `:baselineprofile`。Kotlin 文件 234 个（新增 `ETS100AnswerLocalJsonParser.kt`），全仓文件约 860 个（不含 `.git`）。
- **本次工作（2026-11-28 18:50 用户明确确认“继续”后）已按下面第 3 节应用了改动**，
  共 45 个已跟踪文件改动、12 个文件删除，`git diff --stat`：292 行新增、3070 行删除；
  另新增 1 个 Kotlin 文件 `ETS100AnswerLocalJsonParser.kt`（257 行，未跟踪）。
  改动清单见 §3（已应用）。构建验证见 §4：
  两项 Python 检查（`check_compatibility.py`、`check_module_boundaries.py`）本地通过；
  Gradle 构建在本沙箱内**未成功**（沙箱环境限制，见 §4），需在用户自己的仓库跑 CI 验证。
- **与原方案的两处重要偏差（以实际代码为准）**：
  1. §3.1 原方案说“调用已有的本地模板解析”——**实际没有现成的纯 Kotlin 解析器**，
     `ETS100AnswerLocalTemplate` 仍走 `.so`。本次新写了
     `data/ets100/.../ETS100AnswerLocalJsonParser.kt`（`parseLocalContentJson`），
     并把 `ETS100AnswerReader.kt` 里 `parseContentJson` 专用的两个助手也移入该文件，
     使 `ETS100AnswerReader.kt` 从 1025 行降到 785 行（模块边界上限 800 行）。
  2. `config/config.json` **不在 app assets 里**，只是仓库侧配置，所以
     `RemoteConfigManager.fetchConfig()` 改为直接返回按本地默认值构造的
     `RemoteConfig`（与 `config/config.json` 本地版值一致），而非“读 assets”。
  3. `AppIntegrityGuard` 已核实（§4）：**确实绑定包名+签名 SHA**，但 `enabled == false`
     时直接跳过；本地版把两处 `isIntegrityCheckEnabled()` 默认值都改成 `false`
     （`FeAccountManager` 恒返回 `false`，`RemoteConfigManager` 无缓存时默认 `false`），
     所以换自己签名后解析/云端库的完整性校验默认关闭；`EXPECTED_SIGNATURE_SHA256`
     未设置时用全零占位，仅 release 构建者须填自己 keystore 的真实 SHA-256。

## 1. 最重要的发现：2.3.6 的解析授权其实已经本地化了

之前按 BillWGong 的 2.3.0 推断“解析要联网找 LastStudio 授权”，在 2.3.6 上**不成立**。
核实结果：

| 项目 | 2.3.6 实测 |
|---|---|
| `.so` | `app/src/main/jniLibs/arm64-v8a/libresolver.so`、`libcloud.so`（仅 arm64），`RESOLVER_VERSION.txt` 写明：`libresolver.so 来自 ets_resolver@7fb8a7a（离线版门禁关闭 RESOLVER_OFFLINE=1）` |
| `data/ets100/.../ResolverAuthorizer.kt` | 已改用 `LOCAL_ACCESS_TOKEN = "local-device"`，`PUBLIC_KEY_B64 = LocalResolverAuthService.PUBLIC_KEY_B64`，不再调 `https://api.lastudio.cc/client-auth/...`。该文件里 `api.lastudio.cc` 出现 0 次 |
| `data/ets100/.../LocalResolverAuthService.kt` | 进程内在 `127.0.0.1` 随机端口起一个本地授权服务，用内置 Ed25519 密钥对即时签发 grant（有效期 600 秒），`.so` 向它 `POST /client-auth/features/authorize`。解析不再依赖 LastStudio 账号与远端授权服务 |
| `app/.../FeApplication.kt` | 注释已写明“答案解析授权改为设备内本地签发，不再依赖 LastStudio 账号或远端 signingPublicKey” |
| 纯 Kotlin 解析 | `data/ets100/.../ETS100AnswerReader.kt` 已有 `structure_type` 常量：`collector.role / picture / read / 3q5a / choose / fill / dialogue / repeat_essay`；`ETS100AnswerLocalTemplate.kt`、`ETS100AnswerResourceScanner.kt` 按 `structure_type` 解析本地 `content.json`。但注意：主路径 `ETS100AnswerReader.parseContentNative()` 仍走 `ResolverContract.parseTask`（即 `.so` 的跨平台固定契约），纯 Kotlin 解析目前是辅助/兜底，不是主路径（见 §3.1） |
| ETS100 直连云端 | `data/ets100/.../ETS100ApiClient.kt`：`API_BASE_URL = "https://api.ets100.com"`，`CDN_BASE_URL = "https://cdn.subject.ets100.com"`，不走 LastStudio 中转（按 `ets读取/API_DOC.md` 的签名协议） |
| 本地模式 | `ETS100FileReader` / `ETS100AnswerResourceScanner` 读 `.../com.ets100.secondary/files/Download/ETS_secondary/resource/*/content.json`，配合 Root / Shizuku / 零宽字符直读（`FeApplication` 初始化 Shizuku/Sui） |

所以本地版的核心工作**不是**重写授权（已完成），而是：清掉残留的 LastStudio
账号/远程配置/更新/捐赠/发版链路，并把 `.so` 固定为仓库自带版本、把纯 JSON
解析接成可用的兜底。

## 2. 残留盘点（改动前的 grep 实测，2026-11-28；改动后的复查见 §4）

全仓（排除 `.git`、`.so`、`.png`）搜 `lastudio|LastStudio|api.lastudio.cc|lastudio.cc`：
约 60 个文件命中。按性质分类：

### 2.1 仍需处理 — 代码里真的会联网 / 会挡构建

| 文件 | 内容 |
|---|---|
| `data/content/.../RemoteConfigManager.kt:23` | `CONFIG_BASE_URL = "https://api.lastudio.cc/software/fe/config"`；`FeApplication.checkRemoteConfig()` 启动即拉取，含 killSwitch / 强制更新 / 公告 / 验证码（`verificationCode`）。`signingPublicKey()` 优先用后端下发值 |
| `data/account/.../FeAccountApi.kt:324` | `BASE_URL = "https://api.lastudio.cc"`，LastStudio 账号登录/注册/绑定/改密全套 |
| `data/account/.../FeAccountManager.kt:171`、`FeAccountExceptions.kt:4`、`FeAccountProfileApi.kt:109`、`AvatarRepository.kt:31` | 账号会话、头像 host 白名单只允许 `api.lastudio.cc` |
| `data/account/.../FeCapSolver.kt:27,115-116` | 验证码求解端点 `https://lastudio.cc/cap/f0d2ec6d51/`，Origin/Referer `lastudio.cc` |
| `data/content/.../LegalAgreementRepository.kt:31-32` | 协议从 `https://api.lastudio.cc/legal/agreement`、`/terms` 在线拉取 |
| `feature/shared/.../AccountWebUrls.kt:7-8` | 注册 `https://auth.lastudio.cc/register`、账号中心 `https://lastudio.cc/account` |
| `feature/shared/.../InAppRegisterScreen.kt:31,128,131,137` | 内嵌 LastStudio 注册页，只放行 `auth.lastudio.cc` / `lastudio.cc` |
| `feature/shared/.../EtsEightSeriesLocalModeDialog.kt:136` | 从 `https://oplist.lastudio.cc/api/fs/get?path=...` 下载旧版 e听说安装包 |
| `feature/settings/.../AboutScreen.kt:58-59,130,138` | 官网 `https://lastudio.cc`、网盘 `https://oplist.lastudio.cc/Fe_android` |
| `feature/settings/.../SettingsScreen.kt:165,169` | 设置页链接 `https://lastudio.cc` |
| `feature/read/.../ReadExport.kt:17` | 分享签名 `Fe守护你的答案喵~ 官网:lastudio.cc` |
| `config/config.json` | `announcementMessage` 含 lastudio.cc 与 QQ 群 1102410958；`donateEnabled: true`；`verificationCode: "fe666"`（防倒卖验证） |
| `config/get_verification_code.py:14`、`config/sync_manual_config.py:16` | 拉取 `laststudio/Fe_config` 的远程配置 |
| `app/src/main/AndroidManifest.xml:34-45`、`app/.../res/values/strings.xml:4`、`core/platform/.../AppIntegrityGuard.kt:25-28` | LastStudio 版权/合规声明（仅文本，但 `AppIntegrityGuard.ensureResolver/ensureCloud` 的完整性校验逻辑**未核实**，改前必须先读该文件） |

### 2.2 仍需处理 — CI / 发版链路（无 secrets 就跑不起来）

| 文件 | 内容 |
|---|---|
| `.github/actions/fetch-latest-resolver/action.yml` | 默认 `laststudio/ets_resolver` 私有仓库，用 token 下载最新 `libresolver.so`/`libcloud.so` 并校验 SHA256SUMS；无 token 直接失败 |
| `.github/workflows/build-release.yml` | `PUBLIC_RELEASE_REPOSITORY: laststudio/Fuck_ets100`；步骤：fetch-latest-resolver（`secrets.PUBLIC_RELEASE_TOKEN`）→ 解码 keystore（`ANDROID_KEYSTORE_BASE64`）→ 发版到 laststudio → 生成更新日志（`--apk-url https://lastudio.cc/dl/Fe/latest`）→ 同步远程配置（`LASTUDIO_PUBLISHER_TOKEN`、`laststudio/Fe_config`）→ 蓝奏云（`LANZOU_*`）→ OneBot 群通知（`ONEBOT_*`） |
| `.github/workflows/deploy-apk.yml` | 同上，另有发布密钥硬校验（`PUBLIC_RELEASE_TOKEN`、`LASTUDIO_PUBLISHER_TOKEN`、`CONFIG_GITHUB_TOKEN`、`GITEE_*`、`LANZOU_*` 等 7 个缺一不可），默认更新地址 `https://lastudio.cc/dl/Fe/latest`，还有 SFTP 上传到“服务器 A/B” |
| `.github/workflows/sync-public-docs.yml` | 把 README/update 同步到 `laststudio/Fuck_ets100` 的 `public` 分支 |
| `.github/workflows/verify-build.yml` | 本身是**唯一不需要 secrets 就能跑**的工作流：JDK 21 → 模块边界检查 → `./gradlew assembleDebug` → `testDebugUnitTest`。但注意：release 验证步骤只在 `workflow_dispatch` 时跑，且要 `ANDROID_KEYSTORE_*` secrets |
| `scripts/architecture/check_compatibility.py:68-75, ~90` | **陷阱**：`verify-build.yml` 调用的兼容性检查**强制要求** `RemoteConfigManager.kt` 含 `https://api.lastudio.cc/software/fe/config`、`FeAccountApi.kt` 含 `https://api.lastudio.cc`、`AboutScreen.kt` 含 `https://oplist.lastudio.cc/Fe_android`、`update_remote_config.py` 含 `https://lastudio.cc/dl/Fe/latest`，还锁定 `applicationId`、`versionCode = 30`、`versionName = "2.3.6"`、`EXPECTED_SIGNATURE_SHA256`。改上面任何一处 URL，必须同步改这个脚本，否则 `verify-build` 必失败 |
| `scripts/release/update_remote_config.py:29-30,41,288-299` | 发布配置到 `https://api.lastudio.cc/publisher/software/fe/config`，默认 `laststudio/Fe_config` |
| `scripts/release/sync_public_docs.py:42`、`upload_lanzou.py`、`notify_onebot.py` | 同步公开文档 / 蓝奏云 / OneBot，本地版不需要 |
| `tools/build-release-signed.sh:14,19` | 默认生产签名 SHA 与 `app/build.gradle.kts` 相同（见 §3.3） |

### 2.3 已处理 / 仅提示文案（不用删代码，改文案即可）

- `feature/account/.../FeLoginScreen.kt`、`CloudActivationScreen.kt`、`FeAccountScreen.kt`、
  `FeAccountGate.kt`、`feature/onboarding/.../OnboardingAccountStep.kt`、
  `OnboardingCloudBindingStep.kt`、`OnboardingViewModel.kt`、`feature/shared/.../LastStudioAvailability.kt`：
  LastStudio 登录/注册入口**已停用**，只剩“已停用，请改用 E 听说账号”的提示卡片与
  `saveLastStudioSkipped / isLastStudioSkipped` 开关。本地版保留提示、删掉残留的
  “LastStudio 已离线/正在连接 LastStudio”等状态文案（`feature/home/.../HomeScreen.kt:242-267`）。
- `feature/read/.../AutoCompleteEngine.kt:435,455-456`、`ReadCloudHomeworkListLoader.kt:65-67,160`、
  `feature/shared/.../EtingshuoBindingCard.kt`、`EtingshuoLocalLoginCard.kt`：
  已明确“不再请求 LastStudio 绑定会话，统一要求登录 E 听说账号”。`AutoComplete*` 文件名里
  的 `lastudio_backend` 字样只是注释里的对齐说明。
- `data/ets100/.../ResolverAuthorizer.kt`、`LocalResolverAuthService.kt`、`FeApplication.kt:46`：
  注释里“不再依赖 LastStudio 账号”——是已完成本地化的证据，保留注释。
- `README.md`、`USER_AGREEMENT.md`、`update.md`、`ets读取/*.md`：文档提及，不影响构建；
  本地版应重写 `README.md`（见 §3.5），`USER_AGREEMENT.md` 中禁止反编译/伪造服务端签名的
  条款与本地版行为直接冲突，**不要原样保留**，需另写本地版说明。

### 2.4 签名（grep 实测）

- 官方签名 SHA256 `95fdebb3682f7c529584cfe11f27b73557426d211d53688beaa18434fdd84cfe`
  只出现在两处：`app/build.gradle.kts:21`（`officialSignatureSha256` 默认值）和
  `tools/build-release-signed.sh:14,19`（`FE_PROD_SHA256` 默认值）。
- `app/build.gradle.kts` 已支持 `EXPECTED_SIGNATURE_SHA256` 环境变量覆盖，
  但缺省会回落到官方值，且 `require(...)` 强制 64 位 hex；无 keystore 时 release
  配置回落到 `~/.android/debug.keystore`（若存在）。

## 3. 改动方案（已应用，2026-11-28 晚；与原方案的两处偏差见 §0）

### 3.1 解析路径：把纯 JSON 解析接成兜底（核心，约 1 处）

**实际做法（与原方案不同）**：原方案假设“已有本地模板解析可调用”，实测没有——
`ETS100AnswerLocalTemplate` 仍调 `parseContentJson()` 走 `.so`。因此新写了
`data/ets100/.../ETS100AnswerLocalJsonParser.kt`（`internal object ETS100AnswerLocalJsonParser`）：

现状：`ETS100AnswerReader.parseContentNative()` → `ResolverContract.parseTask`
（`.so` 契约，`op: parse_homework_set`），失败抛 `ResolverAuthorizationDeniedException`。
`ETS100AnswerReader` / `ETS100AnswerLocalTemplate` 里已有按 `structure_type` 的纯
Kotlin 解析（`collector.role` → `info.question[].std[].value`；
`collector.choose` → `info.xtlist[].answer` + `xxlist`；
`collector.fill` → `info.std[].xth` + `value`；
`collector.picture` → `info.std[].value`；
`collector.read` → `info.value` 原文；
`collector.3q5a` → `info.question[].std[]` 多答案；
`collector.dialogue` → `info.question[].std[].value`；
另有 `collector.repeat_essay`；文本清洗：去 `ets_th{数字}` 前缀、HTML 标签、零宽空格）。

改法（只改 `ETS100AnswerReader.kt` 的 `parseContentNative` 调用点，不动 `.so`）：
在 `contract.ok` 为 false 时，先调用已有的本地模板解析；本地解析成功则返回其结果，
只有本地也解析不出才抛原异常；并在日志/返回值里标注 `source=local-json-fallback`。
同时在 `ResolverAuthorizer` 文件头注释补一句：本地版授权由
`LocalResolverAuthService`（127.0.0.1 自签）提供，与 LastStudio 无关。
**不要**删除 `LocalResolverAuthService.kt` 内置密钥对——删了 `.so` 的 grant 验签会失败；
但要知道：密钥在源码里，任何人拿到源码都能自签 grant，这是本地版的固有属性，
不要对外宣称“仍有私有校验”。

**已应用的实际改法**：新文件 `ETS100AnswerLocalJsonParser.kt` 内含
`parseLocalContentJson()`（覆盖 `collector.role/dialogue/3q5a/choose/fill/picture/read/repeat_essay`
及 `word.*` 通用兜底：question → xtlist → std；先去 `ets_th{数字}` 前缀再清洗 HTML/零宽空格；
choose 的 `correctAnswer` 取答案首字母下标）与两个从 `ETS100AnswerReader` 移入的助手
（`nativeOriginalContent`、`applyResTemplateIfPossible`）。
`ETS100AnswerReader.parseContentJson()` 把 `parseContentNative` 包在 try/catch 里：
失败时记 `Log.w(... source=local-json-fallback ...)`，调本地兜底，有题目即返回
（跳过 `applyResTemplateIfPossible`，res 模板规范化也要走 `.so`，故兜底题目 `score=null`、
无 res 题号）；兜底为空才重抛原异常；native 返回空数组时同样走兜底。
`ResolverAuthorizer.kt` 文件头已补本地授权注释。`LocalResolverAuthService` 内置密钥对未动。

### 3.2 账号与远程配置：删模块调用，不删整个模块（避免大面积重构）

- `data/content/.../RemoteConfigManager.kt`：`CONFIG_BASE_URL` 改为本地
  `config/config.json`（随 APK 打包的 assets/内置默认值）；`checkStatus()` 网络失败时
  返回本地默认配置而不是抛 `NetworkException`；`signingPublicKey()` 返回
  `LocalResolverAuthService.PUBLIC_KEY_B64`（与 `ResolverAuthorizer` 一致）；
  `isIntegrityCheckEnabled()` 默认改为 `false`（本地版不做远端完整性开关）。
  同步改 `scripts/architecture/check_compatibility.py` 里对该 URL 的强制断言，
  否则 `verify-build` 失败。
- `FeApplication.kt`：`checkRemoteConfig()` 改为只读本地配置（或直接去掉启动调用，
  保留 `updateStatusRepository` 的本地状态）；`legalAgreementRepository.refresh()` 的
  网络同步改为静默跳过（本地已有缓存协议文本）。
- `data/account` 模块（`FeAccountApi.kt` / `FeAccountManager.kt` /
  `FeAccountProfileApi.kt` / `AvatarRepository.kt` / `FeCapSolver.kt`）：
  本地版最小改法是让 `FeAccountManager` 的 LastStudio 登录入口直接返回
  “LastStudio 账号服务已停用，请登录 E 听说账号”（与 `FeLoginScreen` 现有文案一致），
  并把 `FeAccountApi.BASE_URL`、`FeCapSolver.DEFAULT_ENDPOINT`、
  `AvatarRepository` 的 host 白名单、`LegalAgreementRepository` 的在线协议 URL
  全部删掉或指向本地空实现；不要留着一个会联网到 `api.lastudio.cc` 的代码路径。
  同步改 `check_compatibility.py` 里对 `FeAccountApi.kt` 的 URL 断言。
- `feature/shared/.../AccountWebUrls.kt`、`InAppRegisterScreen.kt`：删除这两个文件，
  并删掉引用它们的 import（`FeLoginScreen` 等已改用 `LastStudioUnavailableCard`，确认无其他引用后再删）。
- `feature/shared/.../EtsEightSeriesLocalModeDialog.kt:136`：删掉从
  `oplist.lastudio.cc` 下载旧版 e听说 APK 的分支，改为提示用户自行准备对应版本。
- `config/config.json`：`donateEnabled` 改 `false`；`announcementMessage` 改为本地版公告
  （去掉 lastudio.cc 与 QQ 群）；`verificationCode` / `verificationTitle` /
  `verificationMessage`（防倒卖验证）整段删掉；`isForce` 改 `false`。
- `config/get_verification_code.py`、`config/sync_manual_config.py`：删除（拉取
  `lastudio/Fe_config`）。
- `donate/` 模块：删除或在设置页隐藏入口（先确认 `feature/settings` 对它的引用，
  只删引用后无用的部分）。

### 3.3 签名与 CI（按任务要求，全部改为占位 / 无 secrets 可跑）

- `app/build.gradle.kts`：
  ```kotlin
  // 本地版：不再默认官方签名。未设置 EXPECTED_SIGNATURE_SHA256 时不强制官方值；
  // debug 构建不需要签名校验，release 构建由构建者用自己的 keystore 生成指纹后填入。
  val expectedSignatureSha256 = System.getenv("EXPECTED_SIGNATURE_SHA256")
      ?.trim()?.takeIf { it.isNotEmpty() }
  // 只有设置了该变量时才写入 BuildConfig 并做 64 位 hex 校验；未设置时用空字符串占位。
  ```
  同时把 `officialSignatureSha256 = "95fdebb3…"` 这一行删掉（不要留作默认值）。
  `tools/build-release-signed.sh` 里的 `FE_PROD_SHA256` 默认值同步删掉。
  **不要生成、不要提交任何真实 keystore**（`.gitignore` 已覆盖 keystore 类文件，
  提交前再核对一次）。
- `.github/actions/fetch-latest-resolver/`：**整个目录删除**。`.so` 固定用仓库自带的
  `app/src/main/jniLibs/arm64-v8a/libresolver.so` / `libcloud.so`
 （`RESOLVER_VERSION.txt`：`ets_resolver@7fb8a7a，RESOLVER_OFFLINE=1`），并在
  `verify-build.yml` 里加一步 `sha256sum` 记录两个 `.so` 的哈希（只记录，不校验远端）。
- `.github/workflows/build-release.yml`：重写为本地版——只保留
  `workflow_dispatch` → JDK 17 → `./gradlew :app:assembleRelease`（需构建者自备 keystore
  并在 workflow 里填 `ANDROID_KEYSTORE_BASE64` 等 4 个 secrets，**不填则只出 debug 包**）
  → 上传 artifact 到本仓库的 Release（`github.repository`，不要写死
  `laststudio/Fuck_ets100`）。删掉：fetch-latest-resolver、发版到 laststudio、
  `update_remote_config.py`、蓝奏云、OneBot、SFTP、`PUBLIC_RELEASE_REPOSITORY`。
- `.github/workflows/deploy-apk.yml`：**删除整个文件**（它是面向 laststudio 官方发版的，
  含 7 个必填 secrets、蓝奏云、SFTP、远程配置同步，本地版不需要）。
- `.github/workflows/sync-public-docs.yml`：**删除整个文件**（目标是 `laststudio/Fuck_ets100`）。
- `.github/workflows/verify-build.yml`：保留并改为本地版可跑：
  JDK 21 → `check_module_boundaries.py` → `check_compatibility.py`（先按 §3.2 改掉
  LastStudio URL 断言）→ `./gradlew assembleDebug` → `testDebugUnitTest`。
  把 `workflow_dispatch` 下的 release 验证步骤改为 `if: false` 或删掉（它要
  `ANDROID_KEYSTORE_BASE64` 等 secrets）。
- `scripts/release/update_remote_config.py`、`sync_public_docs.py`、`upload_lanzou.py`、
  `notify_onebot.py`、`test_onebot_notify.py`：删除（或至少从工作流中断开引用）。
  `scripts/release/check_release_ready.py` / `read_version.py` / `extract_changelog.py`：
  保留前先确认它们不引用 `lastudio.cc`（`extract_changelog.py` 接收 `--apk-url` 参数，
  调用方改成本仓库 Release 地址即可）。

### 3.4 文案与品牌残留（构建不挡，但本地版不应再出现）

- `README.md`：重写为本地版说明（来源、版本、本地行为、免责声明），删掉
  lastudio.cc / fe-web.lastudio.cc / oplist.lastudio.cc / GitHub Releases
  （laststudio）的下载链接与“官方极速下载”文案。
- `USER_AGREEMENT.md`：不要原样保留（其中禁止反编译/伪造服务端签名的条款与本地版
  行为冲突）。改为一页本地版说明：仅供学习交流、复习核对，不用于正式考试作弊；
  ETS100 账号密码只保存在本机，不上传任何第三方服务器。
- `AboutScreen.kt`（官网/网盘链接）、`SettingsScreen.kt`（lastudio.cc 链接）、
  `ReadExport.kt`（分享签名里的 `官网:lastudio.cc`）、`HomeScreen.kt`（“正在连接
  LastStudio / LastStudio 已离线”等状态文案）、`strings.xml` 的
  `proprietary_legal_notice`、`AndroidManifest.xml` 的 `com.laststudio.security.*`
  meta-data、`AppIntegrityGuard.kt` 的版权声明：逐处改为本地版文案或删除。
  其中 `AppIntegrityGuard.ensureResolver / ensureCloud` 必须先读源码再决定
  （本次未核实其完整性校验是否绑定签名，见 §4）。

### 3.5 版本号

本地版建议 `versionName` 保持 `2.3.6` 不变、另加后缀区分，例如
`2.3.6-local`，`versionCode` 保持 `30`（`check_compatibility.py` 锁定了这两个值，
改了要同步改脚本）。不要冒充官方 2.4.x。

## 4. 验证结果（本次，改动应用后）

- **AppIntegrityGuard 已核实**：`core/platform/.../AppIntegrityGuard.kt` 的 `ensure()` 同时校验
  （1）包名等于 `buildInfo.expectedPackageName`、（2）运行时签名 SHA-256 等于
  `buildInfo.expectedSignatureSha256`（缺失/无效配置也拒绝）、（3）两个 `.so` 的
  `selfIntegrityCheck()`。但 `ensureResolver/ensureCloud` 在 `enabled == false` 时直接返回。
  调用链：`ResolverAuthorizer.configureResolver/configureCloud` 取
  `AccountAccess.isIntegrityCheckEnabled()`，即 `FeAccountManager`（本地版已改为恒 `false`）
  与 `RemoteConfigManager`（无缓存默认 `false`）。因此本地版默认跳过该校验，
  换自己签名后解析不被拦截；但若日后有人把 `integrityCheckEnabled` 置回 `true`，
  全零占位 SHA 会触发“签名证书不匹配”——release 构建者必须填自己 keystore 的真实 SHA-256。
- **Python 检查（本地已跑，通过）**：
  - `python3 scripts/architecture/check_compatibility.py --root .` → `Compatibility guard passed.`（exit 0）。
  - `python3 scripts/architecture/check_module_boundaries.py` → `Module boundary check passed.`（exit 0）。
    注意：刚加完兜底解析器时曾失败（`ETS100AnswerReader.kt` 1025 行 > 800 行上限），
    已把兜底解析器抽到新文件 `ETS100AnswerLocalJsonParser.kt`（257 行），
    `ETS100AnswerReader.kt` 回到 785 行，才通过。
  - `tools/build-release-signed.sh` 经 `bash -n` 语法检查通过；两个新 workflow 的 YAML 解析通过。
- **grep 复查（改动后，纯文本检索）**：
  - `lastudio|LastStudio`：代码里已无联网调用；残留全部是注释、“已停用”提示文案、
    停用提示组件（`LastStudioUnavailableCard`）与 `check_compatibility.py` 里
    forbid 断言用的字符串本身。另有 `EtingshuoBindingCard` 注释称“绑定接口仍由 LastStudio
    后端完成”——该注释已过期（绑定走 `FeAccountApi.request()`，现恒抛错），待清理。
  - `api.lastudio.cc`：代码里剩 0 处联网引用（仅注释/断言字符串）。
  - 官方签名 `95fdebb3…`：0 处（`app/build.gradle.kts` 与 `tools/build-release-signed.sh`
    的默认值均已删；`RESOLVER_VERSION.txt` 等只提 `ets_resolver@7fb8a7a`，与签名无关）。
  - `laststudio/ets_resolver` 私有仓库引用：0 处（`fetch-latest-resolver` 整个目录已删）。
  - `api.ets100.com` / `cdn.subject.ets100.com`：保留，这是 ETS100 官方接口（本地版云端模式用它，不走 LastStudio）。
  - 删文件断链检查：`InAppRegisterScreen`、`fetch-latest-resolver`、
    `update_remote_config.py`、`deploy-apk.yml`、`sync-public-docs.yml`、`FeAccountApi.BASE_URL`
    全仓无引用残留；`FeAccountProfileApi.request()` 已改为恒抛错（此前拼空 BASE_URL）。
    ⚠️ 2026-11-28 晚 CI 证明这条当初查漏了：`AccountWebUrls.kt` 删掉后，
    `ACCOUNT_CENTER_URL` 仍被 `AccountBindingsScreen.kt` / `FeAccountScreen.kt`
    引用，导致 verify-build #1–#22 全部在 `compileDebugKotlin` 失败。
    已修（提交 `ffae0144`，见 §4 CI 一节），之后全仓 grep 该常量 0 处。
- **构建（Gradle，本机未成功——沙箱环境限制，非项目问题；未产出 APK，不要声称构建通过）**：
  - 尝试 1–5（wrapper + sdkmanager）：Java 的 `HttpURLConnection` 在沙箱出口代理做
    CONNECT 隧道时抛 `NoSuchElementException`（`doTunneling`），`./gradlew` 下载 Gradle
    发行版和 `sdkmanager` 下载 SDK 包都失败；`JAVA_OPTS` 代理凭据与
    `~/.gradle/gradle.properties` 的 `systemProp.http/https.proxy*` 均已配，仍失败。
    另发现 `JAVA_OPTS` 里的 `-Dhttp.nonProxyHosts=localhost|127.0.0.1` 未加引号时 `|`
    会打断 shell `eval`（`sdkmanager: 1: eval: 127.0.0.1: not found`）。
  - 绕过 Java 联网：curl（走代理 env 正常）直下 Temurin JDK 21、Gradle 9.6.1、SDK 包；
    但 `/opt` 是易失的，两次被重置（JDK/SDK 消失），`/tmp` 只有 512M 且一度 100% 满，
    导致下载的 zip 截断损坏。最终工具链改放持久位置 `~/workspace/.build-tools/`
    （JDK 21 + Gradle 9.6.1 + Android SDK：platform android-36、build-tools 36.0.0、
    license 文件已写）。
  - SDK 37 问题：稳定渠道 `repository2-1.xml` 里最高只有 `platforms;android-36`
    （`platform-36-ext19_r01.zip`），`platform-37_r01/r02.zip` 返回 404；本机构建验证
    只能用 SDK 36 的隔离副本（`~/workspace/.fe-build-test/`，仅把 `compileSdk/targetSdk`
    37→36，`~/workspace/fe-local/` 本体仍为 37，未动）。
  - Gradle 守护进程握手失败（最终 blocker）：守护进程能正常启动并监听 127.0.0.1
    随机端口（`ss` 可见 LISTEN，手动 TCP 连接成功），但客户端每次都在 3–6 秒内报
    `Could not dispatch a message to the daemon`（`Broken pipe`），守护进程日志里完全
    没有收到客户端连接的记录；清掉 `~/.gradle/daemon` 注册表、`--no-daemon`、`-Xmx2g`、
    前台/后台均同样失败。属本沙箱的 Gradle 客户端–守护进程 IPC 问题，与项目代码无关。
  - 结论：**本地 `./gradlew :app:assembleDebug` 未验证成功，未产出 APK。**
    验证路径是用户建仓后跑 `verify-build.yml`（GitHub Actions 的 Ubuntu runner 上装
    JDK 21 + SDK 37，`assembleDebug` + 单元测试）。本机工具链与隔离副本保留在
    `~/workspace/.build-tools/`、`~/workspace/.fe-build-test/`（可删）；重试前建议先在
    干净环境确认 Gradle 守护进程能握手。
- **CI 验证（GitHub Actions，2026-11-28 晚，已通过 ✅）**：
  - 仓库：`tangt875f4b-crypto/Fe-local`（公开），分支 main。
  - `verify-build.yml`：#1–#22 全部失败，卡在 `compileDebugKotlin`——原因见上，
    删 `AccountWebUrls.kt` 漏了 `ACCOUNT_CENTER_URL` 的 5 处引用；另 #20 的
    `R.drawable.fe_logo` 报错只是当时 `fe_logo.png` 还没传上去。
    修复提交 `ffae0144`（删掉“官网个人中心 / 在官网管理绑定”入口，邮箱提示改为
    “本地版：邮箱绑定不可用”）后，**#23（ffae014）全部成功**：
    检出、JDK 21、Gradle 缓存、模块边界与兼容校验、构建 Debug APK、单元测试、
    解析器 .so 哈希记录，9 步全绿。
  - `build-release.yml`：手工触发 #1（20:16，提交 ffae014）成功，无 keystore 只出
    debug 包，自动发预发布 Release：
    - Release：[Fe v2.3.6-local-ffae01449e2](https://github.com/tangt875f4b-crypto/Fe-local/releases/tag/v2.3.6-local-ffae01449e2)（prerelease）
    - APK：`Fe_2.3.6-local.apk`，debug 签名
    - ⚠️ 首版 APK 只有 v2 签名（CI 的 Gradle debug 签名没出 v1），用户手机装不上。
      2026-11-28 20:34 已在本地用 `zipalign` + `apksigner`（临时 debug keystore，
      仅用于本次补签，不入库、不提交）重新签名并替换了 Release 里的同名文件：
      `jarsigner -verify` 显示 jar verified，`apksigner verify` 显示 v2/v3 为 true
      （apksigner 的 v1 一栏仍报 false，但 jarsigner 已验过 v1 的 MANIFEST/.SF/.RSA，
      属该工具的显示口径差异，不影响安装）。
    - 替换后：30,895,194 字节（约 29.5 MB）
    - SHA-256：`60f3257439be7ffece38466a81b593cb017d18de90da2342e50aa4e5bd1d9572`
    - 签名证书：`CN=Android Debug`（临时 debug keystore，与 CI 每次生成的 debug
      证书一样，都是临时的；正式版仍需用户自己的 keystore）。
    - 已核对 APK 内含 `lib/arm64-v8a/libcloud.so`（2,322,824 字节）与
      `libresolver.so`（2,697,752 字节），仅 arm64。
    - 下载：https://github.com/tangt875f4b-crypto/Fe-local/releases/download/v2.3.6-local-ffae01449e2/Fe_2.3.6-local.apk
    - 注意：包名与官方 Fe 相同（`com.shuaiqiu.fuckets100`），若手机上还装着官方版，
      必须先卸载官方版再装本地版，否则 Android 会因签名不一致拒绝安装。
  - 签名 release 包仍需用户自己本地生成 keystore，再把
    `ANDROID_KEYSTORE_BASE64` / `ANDROID_KEYSTORE_PASSWORD` / `ANDROID_KEY_ALIAS` /
    `ANDROID_KEY_PASSWORD` / `EXPECTED_SIGNATURE_SHA256` 设为仓库 Secrets。
- **未核实（仍需真机/CI 验证）**：
  1. ~~`AppIntegrityGuard.ensureResolver / ensureCloud` 是否校验 APK 签名 / 包名~~ —— **已核实，见上**。
  2. `libcloud.so` 的云端模式是否还依赖 LastStudio 的 `cloud_mode` 授权之外的
     远端逻辑（`ResolverAuthorizer.ensureCloudAuthorized` 已改成本地 grant，但
     `CloudNative` 的其他调用未逐一核对）。
  3. ETS100 8.x 本地读取兼容性（2.3.0 更新日志提过 7.x 方式可能不兼容 8.x，
     2.3.6 未见针对性修复说明）。
  4. `feature/read` 的自动完成（`AutoCompleteEngine`）在纯本地 + 直连 ETS100
     下是否完整可用——本次只核对了它不再读 LastStudio 绑定会话，未做功能验证。
  5. 新写的纯 Kotlin 兜底解析器未在真题上跑过：`word.*` 的 `std` 项无样例，题干为推断；
     choose 多选答案只认首字母；兜底丢 res 模板信息（`score=null`、无 res 题号）。

## 5. 还剩的坑

- `.so` 只有 arm64-v8a，没有 armeabi-v7a / x86_64；`libresolver.so` / `libcloud.so`
  是闭源二进制，无法自行修复其中的解析 bug，只能等官方题型变化时用纯 JSON 兜底（§3.1）。
- `LocalResolverAuthService` 的 Ed25519 密钥对嵌在源码里，任何人拿到源码都能自签
  grant——本地版不要宣称“仍有私有校验”。
- 云端模式用自己的 ETS100 账号直连 `api.ets100.com`，会顶掉官方客户端的登录，
  不要在考试、录音提交等关键场景使用。
- 官方后续版本（2.4.x 的自动完成、OSS 上传、repeat 解析修复等）不在这个 2.3.6
  底子里，需要自行移植。

## 6. 用户下一步（建仓 + 推上去 + 跑 CI 出 APK）

1. **改动已应用（2026-11-28 晚，用户确认后）**，清单见 §3；`git status`：45 个已跟踪文件
   改动、12 个文件删除（`git diff --stat` 292 行新增、3070 行删除），另新增
   `ETS100AnswerLocalJsonParser.kt`（257 行，未跟踪）。
   构建验证见 §4（两项 Python 检查通过；Gradle 构建本机未成功，CI 是验证路径）。
2. **在自己的 GitHub 账号下新建一个空仓库**（例如 `Fe-local`，不要用 `Fuck_ets100`
   这个名字去冒充官方），把 `~/workspace/fe-local/` 的内容（删掉 `.git` 后重新
   `git init`，或换一个干净目录重新提交）推上去。**不要推到 `laststudio/Fuck_ets100`，
   不要用原来的 remote。** 推之前确认 `.gitignore` 覆盖了 `*.jks` / `keystore`，
   且没有提交任何 secrets。
3. **在新仓库跑 CI**：先跑 `verify-build.yml`（无 secrets 可跑 `assembleDebug`），
   通过后再在本地生成自己的 keystore（`keytool -genkeypair`，只保存在自己电脑，
   不要提交），把 `ANDROID_KEYSTORE_BASE64`、`ANDROID_KEYSTORE_PASSWORD`、
   `ANDROID_KEY_ALIAS`、`ANDROID_KEY_PASSWORD`、`EXPECTED_SIGNATURE_SHA256`
   （用自己证书的 SHA-256）设为仓库 Secrets，再跑改写后的 `build-release.yml`
   出 release APK；安装到已 Root / 已配 Shizuku 的测试机上，用本地已下载的
   e听说作业验证本地模式解析。
