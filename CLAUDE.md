# CLAUDE.md

本仓库的 AI 协作规则（Claude Code、AiCode 等均读取本文件），优先级高于默认通用规则。

> **2026-11-27 重构**：原文 1144 行存在三处结构问题——同一主题分散多处、编号乱序
> （8f 在 8c 前、8e 在 8d 前）、`## 进度上报` 标题下装了 424 行铁律。
> 现按「什么时候要查」重组为 10 章，编号重排为 `N.M`，同一主题只出现一次。
> 旧版备份在 git tag `backup-before-restructure-fef2404`。

---

## 开工速查（每次动手前看这 15 行）

```
红线：  不破坏 fork 关系 │ 密钥不入库 │ 不手改版本号 │ 不加 applicationIdSuffix │ 不并行构建
出包：  aimax apk   （或 sh gradlew :app:assembleArmsoloDebug -PversionCodeOverride=N）
验收：  编译通过 ≠ 完成。改 UI 必须出包 → 装机 → 截图自己核对 → 报「我已验证：…」
等待：  超过 1 分钟的任务用 `scripts/long-task.sh` 分段轮询，每段结束立即汇报
装包：  先问用户「有正在跑的会话吗」
日记：  先改 CHANGELOG → 再出包 → 再验收（日记是构建时打进包的）
副本：  可执行脚本只放 scripts/，/root/bin 下用软链接；文档副本靠 sync-rules 生成
```

**完整细节按需查下面各章。**

---

## 一、红线（违反即返工，不得以「效率」为由跳过）

### 1.1 绝不破坏与上游 Nox 的 fork 关系

**这是项目的存续前提，优先级高于本文件其余所有条款。**

禁止的操作（无一例外）：

- 在 GitHub 仓库设置里点 **"Leave fork network"** 脱离 fork
- 删除仓库后重新创建（fork 关系会丢失）
- 把仓库转移给他人或其他组织
- 将 `origin` 改为非 fork 来源，或把上游历史整体替换
- 任何 `git push --force` / 历史重写，导致与上游的 merge-base 不可追溯
- 把 AiCode（`jieapi/aicode`）加为 remote 或直接 merge

**判据：动手前先问「这会不会断开 fork 关系」。** 以下场景出现时先停下来确认：

| 场景 | 为什么危险 |
| --- | --- |
| `git filter-branch` / `filter-repo` 清理历史 | 重写历史 → merge-base 丢失 |
| `git push --force` / `--force-with-lease` 到 main | 同上，且会冲掉别人的提交 |
| 删除 `.git` 重新 `git init` | 直接断根，fork 关系永久丢失 |
| 把上游 merge 进无共同祖先的历史 | 产生双根历史，`git describe` / `rev-list --count` 失效 |
| 为了「干净」重建仓库 | fork 关系随仓库删除而丢失 |
| `git remote set-url origin <别的仓库>` | 推送目标一旦偏离，fork 网络里就对不上 |

**遇到 GitHub 对 fork 的限制时，只能找绕过办法，不能解散 fork：**

| fork 限制 | 正确对策 |
| --- | --- |
| fork 的 push / tag push 不触发 workflow | 改用 `workflow_dispatch`，由 CI 自己创建 tag 与 Release |
| fork 的 workflow 默认禁用 | 在 Actions 页面授权一次，或用 API `enable` |
| fork 的 PR 不带 Secrets | 在 Actions 设置里单独放行，或改为在 fork 内直接构建 |
| 历史里混入了不该有的提交 | **不重写历史**；新提交回退内容，保留完整历史 |
| 提交信息写错 | `--amend` 只对**未推送**的提交安全；已推送的不改 |

**为什么不能加 AiCode 为 remote**：它（`jieapi/aicode`）与 Nox 没有共同祖先，
merge 进来会产生双根历史，versionCode 体系与 fork 关系同时失效。
只能等 Nox 合入 AiCode 的改动，再从 Nox 同步过来。

三层链：`jieapi/aicode → xzyy03/Nox → steveneng2020/AiMax`。

### 1.2 签名与密钥绝不入库

- `*.jks`、`*.keystore`、`keystore.properties`、`local.properties` 均已被 `.gitignore` 忽略，**不要取消忽略**。
- 推送前扫描：`git ls-files | grep -E '\.jks|keystore\.properties|local\.properties'` 应为空。
- 口令、token、PAT 不写进任何被跟踪的文件，不贴进提交信息。

### 1.3 版本号只由 Git 决定，禁止手改

- `versionCode` = `git rev-list --count HEAD`；`versionName` 由 tag 推导并追加构建日期。
- **禁止**在 `build.gradle.kts` 里写死版本号。
- **禁止**对 `main` 做 `rebase` / `squash` / `push --force`——提交数变小会导致
  versionCode 回退、新包装不上，CI 会直接拦下发版。

### 1.4 所有变体共用同一包名，禁止 applicationIdSuffix

- `debug` / `beta` / `release` 一律是 `com.aimax`，**禁止**加 `.debug` / `.beta` 后缀。
- 理由：本项目自建自用，覆盖安装是期望行为。加后缀会带来三个实际问题——
  同机出现多个应用、私有目录不同导致容器 rootfs 与工作区「消失」、
  debug 包触发 Android 15+ 的 16 KB 兼容性弹窗。
- debug 变体必须与 release 使用**同一签名**（`signingConfig = release`），
  否则包名相同而签名不同会被拒绝覆盖安装（`INSTALL_FAILED_UPDATE_INCOMPATIBLE`）。
- 上游若把后缀改回来，合并后必须立即恢复本约定，并跑 `aimax gate` 确认。

### 1.5 绝不并行跑两个 Gradle 构建

> 2026-11-26 教训：同时起两个构建（一个编译验证、一个出包），两个进程互相
> `--stop` 打断 daemon，连续失败 5 次以上。典型报错：
>
> - `kspUniversalDebugKotlin` 报 `generated/ksp/universalDebug/java/dagger`
> - `mergeExtDexArmsoloDebug` 报 `failed to make parent directories`
> - Kotlin daemon 持锁导致 `Unable to delete directory .../kotlin-classes`
> - `mergeArmsoloDebugResources` 报 `NoSuchFileException`
>
> 更糟的是会连带杀掉对方 daemon（`Gradle build daemon has been stopped:
> stop command received`），两个构建一起废掉。

**判据**：

```bash
ps -ef | grep -c "[j]ava.*[G]radleWrapperMain"   # 1 = 正常单构建，0 = 空闲
```

- 启动构建前先查。**有输出就等它结束。**
- **不要用 `pgrep -f "GradleWrapperMain"`**：它会匹配到自己的轮询 shell
  （命令行里含该字符串），导致误判「有构建在跑」并空等。方括号写法让 grep 排除自身。
- 构建状态损坏时不要反复重试，直接清干净重建：
  `sh gradlew --stop` → `rm -rf app/build build` → 单构建全量重建。
  删了 `app/build` 后**不能**只跑 `packageArmsoloDebug`（会缺 dex）。

**如何保证不并行（不靠自觉）**：

2026-11-27 一天内又违反三次：三个 terminal 标签同跑同一个 compile 任务，
两路各跑满 8 分钟后结果相反（一路 SUCCESSFUL、一路 FAILED），
那个 FAILED 的日志里没有任何编译错误，纯粹被另一路打断。

根因是我**手拼 `sh gradlew`，绕过了 `aimax`** —— 而 `build-lock.sh` 只被 `aimax` 调用。
所以光有「记得用 aimax」这条规则不够，必须在 `gradlew` 本身拦：

| 层 | 机制 | 覆盖场景 |
| --- | --- | --- |
| 1 | `gradlew` 开头 source `.aimax-gradle-guard.sh` | **任何** `sh gradlew` 调用 |
| 2 | `scripts/build-lock.sh`（被 `aimax` 调用） | 走 `aimax` 的路径 |
| 3 | 本条规则 | 剩下的自觉部分 |

`gradlew` 只加了一行 source，逻辑在同目录的 `.aimax-gradle-guard.sh`（**不进 git**）。
这样上游更新 `gradlew` 时最多冲突那一行，逻辑文件永远不会冲突。

**放行例外**：`--stop` / `--status` / `--version` / `-h` 必须放行 ——
`--stop` 正是用来清理卡死 daemon 的，拦了它就没法自救。

**三条行为要求**：

1. **优先用 `aimax build` / `aimax apk` / `aimax test`**，它们内部拿锁且结束自动释放。
2. 若必须手拼 `sh gradlew`，`gradlew` 层会自动拦，**不要设 `AIMAX_ALLOW_PARALLEL=1` 绕过**。
3. **terminal 标签用完必须 `close`**。看到「任务已结束」不等于标签已消失，
   旧标签的进程可能还在跑；开新标签前先确认 `ps -eo args | awk '/^java / && /GradleWrapperMain/'` 为空。

---

## 二、构建与出包

### 2.1 出包必须关闭构建缓存，否则 -P 版本号覆盖会失效

> 2026-11-26 教训：带 `-PversionCodeOverride=133`，产出 APK 的 `versionCode`
> 仍是 127（恰好等于 git 提交数）。原因：`org.gradle.caching=true` 时，
> `versionCode` 的计算结果从缓存里取，`-P` 被旧缓存覆盖——
> `--rerun-tasks` 只强制重跑 task，不清缓存条目。

**推荐用 `aimax apk`**（内部就是 `sh gradlew :app:assembleArmsoloDebug`，
不额外加 cache 参数，出包后自动核验并归档）。

手拼命令时这样写：

```bash
cd /root/.aimax-build && sh gradlew :app:assembleArmsoloDebug \
  -PversionCodeOverride=N -PversionNameOverride=1.0.x \
  > /tmp/vcN.log 2>&1
```

**关于 `--no-build-cache` / `--no-configuration-cache`（2026-11-27 实测更正）**：

旧版说这两个参数「缺一不可」，理由是 `org.gradle.caching=true` 会让 versionCode
计算命中缓存导致 `-P` 静默失效（曾产出 127 而非 133）。**该结论已不成立**：

| 实测 | 参数 | 产出 versionCode | 耗时 |
| --- | --- | --- | --- |
| A | 不加任何 cache 参数 | **999（正确）** | 9m54s |
| B | `--no-build-cache` | **888（正确）** | 6m03s |

两次 `-PversionCodeOverride` 都生效。原因：`-P` 参与 Gradle 的 cache key 计算，
参数变了缓存自然不命中，不需要手动关缓存。

**仍然必须核验**（见下），因为「参数生效」和「打包用的代码是最新的」是两件事。
若将来再遇到 versionCode 不符，先按 2.3 查是否有并发构建，而不是先怪缓存。

**出包后必须核验 APK 里的 versionCode**，而不是相信命令行参数：

```bash
aapt2 dump badging <apk> | head -1   # 看 versionCode= 是否等于 N
```

**同时核验改动真的进了包**：光看 mtime 不可靠（`--rerun-tasks` 在改动前启动时，
产物 mtime 反而比源码新）。要从 APK 里反查特征字符串：

```python
import zipfile
data = zipfile.ZipFile(apk).read('resources.arsc')
print(data.count('新文案'.encode('utf-8')), data.count('旧文案'.encode('utf-8')))
```

### 2.2 出包后必须等构建结束再改动源码

> 2026-11-25 教训：出包命令启动后又改源码，Gradle 用的是启动时刻的代码。
> APK 构建于 19:13、源码改到 19:14，归档并装机的包不含最后那批改动，
> 验收时看到的全是旧行为，还误以为是改动没生效。

- 出包命令发出后，**在 `BUILD SUCCESSFUL` 之前不要改任何 `app/src` 下的文件**。
- 要改代码 → 先等完当前构建 → 改 → 编译验证 → 再出包。
- 出包完成先看两个时间：`APK mtime` 必须晚于 `app/src` 下所有文件的 mtime。
  `pre-commit` 的「APK 包含最新源码」一项会自动拦。
- 归档到 `build-output` 后，装机前再核对一次 `versionCode` 与时间戳。

### 2.3 判断构建状态只看进程，不看日志

> 2026-11-27 教训：同一天连续三次并行启动同参数构建，三路互相 `--stop`
> 打断 daemon，全部失败，白等 11 分钟；三路 fd 还都指向同一个日志，
> 写出 NUL 空洞与重复 Task 行，日志彻底不可读。

**根因是判据错了**：用「日志里有没有 `BUILD SUCCESSFUL/FAILED`」判断构建是否还活着。
那行只在构建**最后**才写，中途看必然是空的 → 误判为「失败了/没起来」→ 又启动一个。

**正确判据**：

```bash
ps -ef | grep -c "[j]ava.*[G]radleWrapperMain"   # 1 = 正常单构建
```

- 判定「还在跑」：进程数 ≥ 1，或日志文件大小仍在增长。
- 判定「已结束」：进程消失 **且** 日志里出现 `BUILD ` 行。
- 启动一次后就等通知/轮询进程，**不要因为「日志没结果」再启动第二次**。
- 真要放弃：`sh gradlew --stop` → 确认 0 残留 → 单跑一次 **且换新日志文件名**。
  复用旧日志会让两次输出混在一起，无法归因。

`scripts/check_no_parallel_build.sh` 会检测并提示（`pre-commit` 已接入）。

### 2.4 看构建日志必须找 `What went wrong`

> 2026-11-26 教训：构建失败后用 `tail -6` 看日志，只看到 `BUILD FAILED`
> 和几句 Gradle 版本警告，误以为「没报错」，白跑两轮。
> 实际错误在 `What went wrong` 段，被 `tail` 截掉了。

- 判断成败看 `What went wrong` 段，或 `grep -E "BUILD |What went wrong"`。
- 不要用 `tail -N`（N 太小）下结论。
- 日志统一写到 `/tmp/vcN.log` 之类固定路径，便于失败后复查。

### 2.5 构建环境失控时，产出的 APK 一律不可信

> 2026-11-22 与 2026-11-23 两次「装上就闪退」的直接原因都是这一条。

**触发信号**（出现任一即视为环境失控）：

- 同一任务短时间内失败两次以上（`processXxxResources FAILED`、
  `transformXxxClassesWithAsm FAILED`、KSP `NoSuchFileException`、
  `Detected multiple Kotlin daemon sessions`）
- 两个 Gradle 构建同时运行（会互相踩缓存，出现「BUILD FAILED 但 tail 仍显示产物」）
- 手动删除过 `app/build` 的子目录（如 `tmp/kapt3`、`generated/hilt`、`intermediates/javac`）

**正确处置**：

```bash
cd /root/.aimax-build
sh gradlew --stop              # 先停所有 daemon，不要用 pkill -f（会误杀 PRoot 主进程）
rm -rf app/build build .gradle # 要么不动，要么全清；部分删除是最坏的做法
aimax apk                       # 重新构建
```

**为什么部分删除反而更危险**：R8 的增量裁剪状态记在 `app/build` 里，
删一部分会让它基于残缺信息裁剪，产出「Manifest 声明了但 dex 里没有」的包。
这种包**编译阶段完全不报错**，只有真机冷启动 `installProvider` 时才崩。

### 2.6 构建必须离开 FUSE 目录

`~/workspace` 是 FUSE 挂载，单次 `stat` 约 99 ms。在该目录内直接编译 Kotlin，30 分钟跑不完。

- 日常开发与编译一律在 **`/root/.aimax-build`**（本地磁盘主副本）。
- 只有需要宿主可见或归档时才写回 `~/workspace/build-output`。
- 统一用 `aimax` 命令，不要自己拼 Gradle 命令。

### 2.7 构建命令与产物约定

统一入口是 `aimax`（`/root/bin/aimax`），它在 `/root/.aimax-build` 执行并自动注入环境变量：

| 用途 | 命令 |
| --- | --- |
| 冒烟编译（日常默认，缓存命中约 20~50 秒） | `aimax build` |
| 推送前单测 | `aimax test` |
| 出可安装的 debug 包（最快，无需 R8） | `aimax apk` |
| 出 release 包但跳过 R8（仅自测） | `aimax fast` |
| 迁移对账 | `python3 scripts/check_migrations.py` |
| 状态 / 同步 | `aimax status` / `aimax push` |

手工执行 Gradle 时必须先 export 这五个变量，否则会失败：

```bash
export JAVA_HOME=/usr/lib/jvm/java-17-openjdk
export ANDROID_HOME=/opt/android-sdk
export ANDROID_SDK_ROOT=/opt/android-sdk
export GRADLE_USER_HOME=/root/.gradle-home      # 默认 ~/.gradle 不可写
export ANDROID_USER_HOME=/root/.android-home    # 默认 ~/.android 不可写，debug 签名需要
```

且一律用 `sh gradlew`（FUSE 上 chmod 不生效，`./gradlew` 会 Permission denied）。

**不要加 `--no-daemon`**：实测 daemon 复用时无改动校验 22 秒，加 `--no-daemon` 后 4 分 52 秒。

- **别用聚合任务做日常验证**：`assembleDebug` / `assembleRelease` / `test` / `build`
  都会跨三个 flavor 全跑，耗时极长。
- 产物：`app/build/outputs/apk/<flavor>/release/app-<flavor>-release.apk`、
  `.../bundle/<flavor>/release/app-<flavor>-release.aab`。
- flavor 按 ABI 拆分：`universal`（arm64-v8a + x86_64）、`armsolo`（仅 arm64-v8a）、
  `x86solo`（仅 x86_64）。
- release 签名凭据读 `app/keystore.properties`；本地通常不存放签名文件，
  CI 从 GitHub secret 还原到 `app/aicode.jks`。

### 2.8 输出物必须分类存放在指定目录

**唯一允许的项目输出根目录**：

```
/storage/emulated/0/Download/AiMax/AiMax开发/        （容器内等价：~/workspace/）
├── build-output/             所有 APK / 构建产物 / 归档包
├── 交接程序/                 交接文档
├── docs/                     规则与规范的异地备份（由 aimax sync-rules 生成）
├── 验收截图/                 真机验收证据
└── keystore/                 签名材料（含口令，绝不入库）
```

- **禁止**把任何产物、文档、临时文件写到 `Download` 根目录或其它位置。
- 新类别输出先在 `AiMax开发/` 下建子目录再放，不要平铺到根。
- 该目录在容器内即 `~/workspace`（PRoot 绑定挂载，同一份文件）。

---

## 三、门禁与提交

### 3.1 门禁必须真的会拦，不是写在文档里

> 2026-11-25 教训：`aimax-gate.sh` 写了八步检查，但 `commit-msg` 钩子没有执行位、
> 连续三次提交都没跑过门禁、UI 检查只覆盖 2 个文件（其余 36 个文件的 100+ 处
> 硬编码完全不检查）。结果是「门禁存在但从不执行」——比没有门禁更危险。

**现行机制**（`core.hooksPath=.githooks`，提交时自动执行）：

| 检查 | 拦住什么 |
| --- | --- |
| UI 设计系统 | 统计卡片类文件的硬编码字号、图标体系混用、绕过统一行组件 |
| 出包版本号 | 命令行传了 `-PversionCodeOverride` 但 APK 里 versionCode 未变（见 2.1） |
| 更新日记日期 | 最新版本日期晚于今天、或早于最近一次提交（见 3.5） |
| 更新日记就绪 | 出包前日记条目不全、格式不符（见 3.4） |
| UI 量化验收 | 改了面板/布局却没新验收截图，或截图里数值列右边缘不齐（见 4.3） |
| 敏感信息 | 暂存内容里的 token / 私钥 |
| Kotlin 括号 | 括号不配对（编译要等几分钟才报错，这里提前拦） |
| 表述规范 | 文档与注释里的「参照 xx / 对标 xx」 |
| 工作区根目录 | 根目录出现 apk / png / html 等临时文件 |
| 出包文件名 | 不符合 `AiMax-<abi>-<版本>-<摘要>-<日期>.apk` |
| 未推送提交 | 有本地提交没 push（做完整体工作必须推送） |
| 钩子执行位 | 见 3.3 |
| 会话提醒 | 装包前有进行中会话时黄字提示（见 4.4） |
| 并发构建 | 见 1.5 |

**规则**：

- 提交前钩子自动跑，不通过就提交不了。`--no-verify` 只允许紧急情况，
  事后必须补跑 `aimax gate`。
- 新增检查项时**必须同时验证它能拦住反例**：注入违规样本确认失败。
  只验证通过等于没验证——检查逻辑写错时会永远显示 PASS。
- 存量违规用文件级 `ui-tokens-exempt: <原因>` 显式豁免，豁免是记录下来的技术债；
  不允许为了「让门禁变绿」把规则改宽或删掉检查项。

### 3.2 同一文件只允许一份，副本必须用软链接

> 2026-11-27 一天内在四个地方发现同一类问题，后果一次比一次严重。

| 副本 | 落后 | 后果 |
| --- | --- | --- |
| `docs/铁律/CLAUDE.md` | 145 行 | 可能照着旧规则干活 |
| `docs/开发规范/aimax-gate.sh` | 12 行 | 可能照着旧脚本操作 |
| `/root/bin/aimax-gate` | 少 2 项检查 | **新加的检查从未执行过，所有人都以为门禁在跑** |
| `/root/bin/aimax` | 11 行 | **上一轮的修正没生效，只是被新建的软链接兜住了** |

**规律：副本不会自己保持同步。** 加一次文件就多一处要记得同步的地方，
而「记得同步」和「记得去读子代理」一样，是靠不住的。

**规则**：

- **可执行脚本只放一份**，在 `scripts/` 下；`/root/bin/` 下一律用软链接：

  ```bash
  ln -sf /root/.aimax-build/scripts/aimax /root/bin/aimax
  ```

- **文档副本必须由脚本生成**，且生成动作挂在自动流程上（`aimax push` → `sync-rules-doc.sh`）。
  手工 `cp` 的副本一律不允许。

- **同一文件出现两份时，先问「哪份是权威」，然后把另一份改成软链接或删掉。**
  不要靠「我记住改两处」解决。

**判据**（可以直接跑）：

```bash
# 脚本：/root/bin 下必须全是软链接
find /root/bin -maxdepth 1 -type f -name 'aimax*' -print   # 应为空

# 文档：副本与源必须一致
diff -q CLAUDE.md ~/workspace/docs/铁律/CLAUDE.md && echo 一致
```

`pre-commit` 已自动检查脚本那一项（三个命令 + 禁止废弃文件重现）。
文档副本由 `sync-rules-doc.sh` 保证——它调 `cp -p` 覆盖，不做增量合并，
所以永远不会「改了一半」。

**为什么不用「双写」或「定时同步」**：两种都要依赖「有人记得跑」。
软链接是文件系统保证的，不需要任何人记得。

### 3.3 钩子丢失执行位 = 门禁静默失效

> 2026-11-26 教训：给 `pre-push` 加了「改 .kt 就跑单测」的检查，
> 推送时 git 只打印一行提示就照常放行：
>
> ```
> hint: The '.githooks/pre-push' hook was ignored because it's not set as executable.
> ```
>
> 检查根本没跑，改动推上去了。索引里记的是 100755、磁盘上却是 600——
> 检出时权限位没保住。同类问题已出现两次（`pre-commit` 也丢过一次）。

- 钩子必须有执行位：`chmod 755 .githooks/*`。
- `pre-commit` 会自检三个钩子的执行位，缺失即拦；新增钩子时加进自检列表，
  并确认索引里是 `100755`（`git ls-files -s .githooks/`）。
- 看到 `hook was ignored` 这类 hint 一律当错误处理。
  **门禁不跑比没有门禁更危险**，因为人会以为检查过了。

### 3.4 更新日记是「构建时打进包」的，必须先改再出包

> 2026-11-27 教训：装机验收发现关于页的更新日记还是旧文案。查下来不是
> 「联网读不到」，而是顺序错了——先出包（包里是当时的 CHANGELOG 快照），
> 后来才改 `CHANGELOG.md`。事后改文件对已出的包无效。

**机制**（`app/build.gradle.kts` 的 `generateChangelog`）：

```
CHANGELOG.md ──(构建时解析)──► assets/changelog.json ──(打包)──► APK
```

日记随包走，离线可读，不依赖网络。所以**包里永远是「出包那一刻」的快照**。

- 顺序固定为：**改 CHANGELOG → 出包 → 装机验收**。
- 改了日记必须重新出包，否则源码里的 CHANGELOG 与包内 `changelog.json` 不一致。

### 这道检查为什么要放在产物上（2026-11-28 事故）

只校验源文件是不够的，我踩过：

```
08:17  出包 vc171        → 包内 changelog.json 快照 = 当时的 4 条
08:41  改 CHANGELOG 到 8 条
       既有门禁全部放行（check_changelog_ready 只查源文件格式与日期）
装完用户看到「日记没更新」
```

**机制**：`generateChangelog` 把 `CHANGELOG.md` 声明为 inputs，但
**CHANGELOG 比源码旧时它判定「没变」就不重跑**，静默沿用旧输出。
所以「改了 CHANGELOG」这个动作本身不保证包里的 JSON 会更新。

**三道强制检查，全部硬失败**：

| 层 | 位置 | 判据 |
|---|---|---|
| 出包前置 | `build-lock.sh acquire`（描述含「出包/apk/assemble」时） | `app/src`/`CHANGELOG.md` 有未提交改动 → 拒绝；CHANGELOG 比任何 `*.kt` 旧 → 拒绝 |
| 出包后产物 | `aimax apk` → `verify_apk_changelog` | 读 APK 内 `assets/changelog.json` 与当场解析的 CHANGELOG 逐条比对，不符 → 不归档 |
| 提交前 | `pre-commit` 第 6c 项 | 同上，针对 `build-output` 里最新的包 |
| 装包前 | `check_apk_changelog.py --dir` | 归档包不一致 → 拒绝安装 |

**判据文件**：`scripts/check_apk_changelog.py`（比对版本号、日期、条目数、每条标题与正文）。

**为什么不能靠「记得」**：2026-11-28 那轮里我违反了 3 条已有规则
（先改日记再出包、出包后归档、装包前问用户），而原门禁一条都没拦住——
因为它们全都在校验源文件。**门禁必须校验产物，且必须自动触发。**

- `aimax apk` 另有 `check_changelog_ready.py` 前置检查（日期、条目、格式）。

**日记写法**（详见 `docs/` 与技能 `aimax-release`）：

- 只写用户可感知的变化，每条一行 `- **粗体短语**：具体说明`，按重要性排序。
- 本项目功能在前，「同步上游新功能」放最后一条。
- 不出现「参照 / 对标」字样；不留已删除功能的条目；日期必须是今天。

### 3.5 更新日记日期必须跟着代码走

> 2026-11-26 教训：代码已改到 11-26、发版也在 11-26，但 CHANGELOG 里最新版本
> 仍写着 `2026-11-25`。关于页读的是内置 CHANGELOG，用户点开「关于」看到过期日期，
> 会以为自己装的是旧版本。

- CHANGELOG 最新版本条目的日期，**必须等于或晚于最近一次提交日期**，
  且**不得晚于今天**。
- 每次改完代码准备提交前，先确认 CHANGELOG 里这一版的日期就是今天。
- 已发布过的版本条目**不许回头改日期**（那是发布历史）。
- `pre-commit` 的「更新日记日期」一项会自动拦（`scripts/check_changelog_date.py`）。

**两条规则冲突时怎么办（2026-11-27 踩过）**：

v1.0.4 已在 11-26 发布上线，之后合并上游、提交日期变成 11-27，
门禁报「最新版本日期早于最近提交」。此时**两个都改不了**：

| 想法 | 为什么不行 |
| --- | --- |
| 把 v1.0.4 日期改成 11-27 | 已发布版本，改了与 GitHub Release 对不上 |
| 不改，硬推 | 门禁拦下，且确实该更新日记 |

**唯一正确的做法是新增版本小节**：在旧版本之前插入 `## vX.Y.(Z+1) — <今天>`，
把本次改动写进去。旧版本一字不动。追加后跑
`python3 scripts/gen-readme-highlights.py` 同步 README。

判断「是否已发布」必须查远端，本地 `git tag` 不算数：

```bash
curl -H "Authorization: Bearer $TOKEN" \
  https://api.github.com/repos/steveneng2020/AiMax/releases
```

**同时要求**：CHANGELOG 里**不许留有已删除功能的条目**。删功能后必须同步删条目，
否则等于对用户说谎。

### 3.6 判断版本历史前必须先 fetch tag

> 2026-11-26 教训：用户问「v1.0.3 发过 Release 吗」，只查了本地 tag 就断言
> 「从未发布过」，实际早已发布。根因是本地 tag 列表是旧的。

任何「某版本是否存在/是否发布」的判断，先执行：

```bash
git fetch --tags origin
```

只信本地 ref 会得出错误结论，且这类错误会直接误导后续决策
（比如据此决定跳过某个版本号）。

### 3.7 改了行为必须同步改测试断言

> 2026-11-26 教训：把缓存命中率从整数百分比改成两位小数（`78.69%`），
> 只改了实现没改单测断言。CI 的 `verify` 阶段 1379 个测试里 5 个失败，
> 三个 Release APK 全都构建成功却卡在测试关，Release job 被跳过，
> tag 和 Release 都没创建。

- 改任何「用户可见的数值/格式/文案」后，`rg` 一遍对应测试文件，同步更新断言。
- 测试是**规格**，不是障碍：断言反映旧行为时改断言，不要删测试。
- 推送前本地跑一次 `aimax test`（`pre-push` 也会跑，但别依赖它兜底）。
- 判断「改的是否只有文案」不够——命中率、耗时、小数位这类都算行为变化。

### 3.8 Git 提交规范

Conventional Commits（`.githooks/commit-msg` 本地校验），
格式 `<type>(<scope>): <subject>`，正文空行隔开。

- **type** ∈ `feat | fix | refactor | docs | style | chore | ci | build | perf | test`
- **scope** 可选，用功能模块：`agent | settings | terminal | workspace | git | ui | mcp | db | core | docs | build | deps`
- **subject** 一行简述，中英文均可，句末不加句号。
  例：`fix(settings): 修复 provider 保存时校验失败`
- 仅紧急情况可用 `--no-verify` 跳过校验。

### 3.9 分支工作流

Tag 驱动发版，平时 `main` 上的提交不影响发布包。

- **新功能 / 复杂多文件改动 / 架构重构** → 开 `feat/xxx` 或 `refactor/xxx`，
  动手前先定好分支名，验证通过后合回 `main`。
- **日常 bug 修复 / 补单测 / CI 与构建配置 / 纯文档 / 资源文案** → 直接提交 `main`。
- **预览版热修复** → 从该 RC Tag 拉 `hotfix/xxx`，见 7.3。
- **合并后清理分支**：`git branch --merged main` 确认后 `git branch -d <branch>`；
  推送过的同步 `git push origin --delete <branch>`。

---

## 四、交付与验收

### 4.1 交付前必须自己验证，不许把验收推给用户

**编译通过 ≠ 完成。** 用户不该成为试错员或挑错员——找 bug、找漏改、验界面是 AI 的活。

本机具备完整的自助验收能力（已实测）：

```bash
# 装包（pm install 读不了 FUSE 路径，必须先拷到 /data/local/tmp）
cp ~/workspace/build-output/AiMax-*.apk /data/local/tmp/aimax.apk
pm install -r /data/local/tmp/aimax.apk

# 启动（activity 在 com.nox 包名下，applicationId 是 com.aimax）
am start -n com.aimax/com.nox.MainActivity

# 截图 → 用 viewImage 自己看
screencap -p /data/local/tmp/s.png && cp /data/local/tmp/s.png ~/workspace/s.png
```

**三层验证，缺一不可**：

| 层级 | 手段 | 能证明什么 | 耗时 |
| --- | --- | --- | --- |
| L1 编译 | `aimax build` | 语法与类型 | 4~6 分钟 |
| L2 单测 | `aimax test` / `--all` | 逻辑 | 1~9 分钟 |
| **L3 真机** | 装包 + 截图 / `Phone screen` | **用户真正看到的** | 5 分钟 |

**L1/L2 全过但功能是坏的**，这轮就发生过（右圈延迟问题）。

交付前必做三件事：

1. **点进改动的那个界面**，截图，自己看图核对内容
2. **看一眼相邻页面**，确认没有副作用
3. **查崩溃**：`logcat -d | grep -E "AndroidRuntime|FATAL"` 应为空

交付说明必须写「我已验证：<页面> 显示 <内容>」，**不许写「请装上看看」**。

例外（只有这三种可以让用户看）：主观审美偏好、需要真机硬件（相机/NFC/蓝牙）、
长期运行稳定性。

### 4.2 出包后必须验证 dex 类定义，未通过不得交付

`BUILD SUCCESSFUL` 不代表包可用。**每次 `aimax apk` 之后、发给用户之前，
必须跑一次类定义检查**：

```python
import zipfile, struct

def dex_classes(data):
    sid_size, sid_off = struct.unpack_from('<II', data, 0x38)
    tid_size, tid_off = struct.unpack_from('<II', data, 0x40)
    cd_size, cd_off = struct.unpack_from('<II', data, 0x60)
    def gs(i):
        o = struct.unpack_from('<I', data, sid_off + i*4)[0]
        p = o; ln = 0; sh = 0
        while True:
            b = data[p]; p += 1; ln |= (b & 0x7f) << sh
            if not (b & 0x80): break
            sh += 7
        return data[p:p+ln].decode('utf-8', 'replace')
    return [gs(struct.unpack_from('<I', data, tid_off +
            struct.unpack_from('<I', data, cd_off + i*32)[0]*4)[0])
            for i in range(cd_size)]

z = zipfile.ZipFile(apk)
allcls = set()
for d in [n for n in z.namelist() if n.endswith('.dex')]:
    allcls.update(dex_classes(z.read(d)))

for t in ['Lcom/nox/AIEditorApp;',
          'Lcom/nox/feature/agent/domain/container/ContainerInstaller;',
          'Lcom/nox/feature/workspace/data/provider/WorkspaceDocumentsProvider;']:
    print(('OK  ' if t in allcls else 'MISS ') + t)
```

**清单里的类必须全部 OK。** 重点盯 `WorkspaceDocumentsProvider`：
它在 `AndroidManifest.xml` 里以 `<provider>` 声明，缺失会导致冷启动直接抛
`RuntimeException: Unable to get provider`，App 完全打不开。

**禁止用字节搜索代替**：`b'XxxClass' in dex_bytes` 会被字符串常量
（日志文案、异常消息）误命中，不能证明类定义存在。

**release 包例外**：经 R8 混淆后类名会变，此方法只适用于 debug 包；
release 包用 `aapt2 dump badging` 核对包名/版本，并跑 `scripts/verify-apk.py`。

### 4.3 UI 对齐必须量化验收，不得目测

> 2026-11-25 教训：面板数值行的单位与数字被 `SpaceBetween` 拆到两端，
> 实测右边缘跨度 **107px**（约 32dp），靠目测整屏截图却判定「数值全部右对齐，通过」。
> 更严重的是验收清单里写着「`tok` 独立成列」——**把自己的 bug 写成了验收标准**。

- 像素级属性（对齐、间距、尺寸）一律用 `scripts/verify_panel_alignment.py` 量，不靠看。
- 验收标准的来源必须是**用户的原话要求**，不能是自己实现的输出。
  写验收清单前先回读用户那句要求，逐字对应，不得用实现细节改写标准。
- 参考实现打开过就必须把几何、间距、对齐逐项量出来对比，不能只看配色与字号。
- `pre-commit` 的「UI 改动的量化验收」一项会检查：改了面板文件就必须有新的验收截图，
  且该截图必须通过对齐检测。

### 4.4 装包前必须确认没有正在跑的会话

> 2026-11-27 教训：为验证新包，直接 `am force-stop com.aimax` 再 `pm install -r`。
> 用户正在排队的会话（含未提交输入、进行中的工具调用）**全部丢失**。
> 更糟的是此前为「停住反复重启」把 `accessibility_enabled` 设成 0，
> 让 App 更难被系统维持。

- 装包前先问一句「**现在有正在跑的任务吗？装包会重启应用**」。用户说可以，再动手。
- **`pm install -r` 自己就会重启进程，不需要先 `force-stop`。**
  多一次 force-stop 只会多一次丢失窗口。
- **不要为了停住 App 反复重启去关无障碍服务**（`accessibility_enabled 0`）。
  正确做法是单次 `am force-stop`，装完再恢复服务。
- `pre-commit` 的「装包前有进行中会话的提醒」会查最近 10 分钟的未完成记录
  （`scripts/check_active_session.py`），有则黄字提示。它**不阻断提交**——
  是否重启是用户的决定，不是门禁能替他做的。

**这条为什么不能只靠技术手段解决**：容器读设备数据库要先停 App，
而停 App 本身就会杀掉会话。所以唯一可靠的做法是**装包前问用户**。

### 4.5 装包前必须比对 schema，并先备份数据库

门禁跑在容器内，**看不到宿主数据库**（`/data/user/0/com.aimax/` 容器无权访问），
所以这三件事必须手动做：

**① 查数据库版本**（容器内可直接读宿主文件的唯一路径是 `~/workspace`，
它 bind mount 到宿主 `Download/AiMax/AiMax开发`）：

```bash
# Root 通道：拷到 workspace（容器可见）
cp /data/user/0/com.aimax/databases/nox_agent_db \
   /storage/emulated/0/Download/AiMax/AiMax开发/chk.db
# 容器内读
python3 -c "import sqlite3; print(sqlite3.connect('/root/workspace/chk.db').execute('PRAGMA user_version').fetchone()[0])"
```

**② 比对 APK 的 schema**：

```bash
python3 -c "
import zipfile, re
z = zipfile.ZipFile(apk)
migs = [n for n in z.namelist() if n.startswith('assets/migrations/') and n.endswith('.sql')]
vers = sorted(int(re.match(r'(\d+)_', n.split('/')[-1]).group(1)) for n in migs)
print(f'{vers[0]}..{vers[-1]}，共 {len(vers)} 个')
print('缺失:', [v for v in range(vers[0], vers[-1]+1) if v not in vers] or '无')
"
```

| 数据库 | APK | 结果 |
| --- | --- | --- |
| 64 | 64 | 可用 |
| 64 | 68 | 可用（Room 自动升级）|
| 68 | 64 | **闪退**（Room 不支持降级）|

**③ 装前备份，禁止 `cp` 拷 WAL 库**：

```python
import sqlite3
c = sqlite3.connect(src)
c.execute("VACUUM INTO '%s'" % out)   # 合并 WAL，产出独立单文件
c.close()
# 验证：PRAGMA journal_mode 应为 delete，PRAGMA integrity_check 应为 ok
```

WAL 模式下未 checkpoint 的写入全在 `-wal` 里，只拷主库 = 得到损坏库 =
Room 读到时**直接删库重建**（2026-11-22 数据清空就是这么来的）。

---

## 五、协作与等待

### 5.1 超过 1 分钟的等待必须分段轮询，每段结束立即汇报

> **目的一直没变**：用户不该在长任务期间只看到「没动静」，不知道是在跑、
> 卡住了、还是失败了。2026-11-27 曾出现「等待 → 停止」循环十几轮、产出零信息。

**手段改过两次，前两次都失败**：

| 版本 | 做法 | 为什么失败 |
| --- | --- | --- |
| 一 | 「派人盯」 | 没有执行主体，纯指望自觉 |
| 二 | 「派子代理，主会话主动 read」 | **结构性缺陷**：子代理的消息只能在主会话两次工具调用之间注入。我在生成回复或等用户时收不到，等报告到了任务往往已结束 |
| **三（当前）** | **同一工具调用内分段轮询** | 结构性保证：只要我不结束回合，就必在盯着 |

**2026-11-28 实测证据**：一次 5m49s 的构建，启动后只发了一条消息就沉默了，
中间 5 分钟用户完全不知进展。根因不是「没派子代理」，是**我结束了回合**。

**做法**：所有可能超过 1 分钟的命令，一律包进 `scripts/long-task.sh`：

```sh
sh scripts/long-task.sh "sh gradlew :app:assembleArmsoloDebug" 100 /tmp/build.log
```

输出形如（每段一行，可直接作为汇报内容）：

```
[09:57:33] 段 1 结束 | 日志 3KB | 进程在跑（已 1m40s）
[09:59:13] 段 2 结束 | 日志 3KB | 进程在跑（已 3m20s）
[10:00:21] 已结束（耗时 4m28s）| 退出码 0 | 10KB 日志
```

- 段长默认 100 秒（上限自动夹到 110 秒，留余量给宿主调用超时）。
- **短命令不会被拖长**：内部每秒查一次存活，命令结束立刻返回。
  （初版用整段 `sleep`，`sleep 1` 被拖成 1m50s，已修）
- 退出码非 0 时自动带出日志末尾 12 行，不用再单独 tail。
- 退出码透传被包装命令，可直接据此判断成败。

**适用范围**（不只构建）：

| 场景 | 典型时长 |
| --- | --- |
| Gradle 编译 / 出包 | 5~9 分钟 |
| 单元测试 | 8~9 分钟 |
| git push（网络不稳时需重试） | 几十秒到几分钟 |
| CI 流水线（verify → build×3 → release） | 10~15 分钟 |
| 下载 APK 资产 | 视网速 |

**无法用本脚本的场景**（如远端 CI 只能轮询 API），退化为「多轮短调用」：
每轮 ≤110 秒，轮末输出状态，绝不发一条就结束回合。

### 5.1a 子代理的正确用途

子代理不是不能用，而是**不适合承担「盯进度」这个职责**（见上表原因）。
它适合：多任务并行、独立探索、批量机械活。

若确实派了子代理做长任务，仍须遵守 5.2 与 5.3（主动读、用看板），
但**不得以「已派子代理」为由不向用户汇报**。

### 5.2 派了必须主动读，否则等于没派

> 2026-11-27 教训：写完这条规则的同一轮就违反了它。出包 8 分 36 秒，
> 派了子代理却一次都没 `task(action="read")` 去取中间汇报，
> 全程只对用户说了一句「约 7 分钟」，之后再无更新。

**机制**：子代理在独立上下文里运行，**不会主动向主会话推消息**（除非整个任务结束）。
它写在 `result-excerpt` 里的中间汇报，只有主会话主动 `read` 才看得到。

- 派完之后，**每隔 1~2 分钟 `task(action="read", id=...)` 读一次**，
  把新增进展转告用户（哪怕只是一句「还在编译，第 5 分钟，日志无错误」）。
- 子代理报「有进展」时，**立即在主会话复述**，不要攒着。
- 任务结束时，把它的结论提炼成对用户有用的信息，而不是原样粘贴。
- 别把「派子代理」当成免责手续——派了不读，和没派一样。

### 5.2a todo 必须跟着进度走，不是开头列一次

> 2026-11-28 教训：一次 9 项的任务，我在开头列了清单，然后**全程一项都没更新**。
> 用户做到最后一项时，界面还显示「0/8 完成、第一项进行中」，
> 截图发过来问「怎么还显示在进行第一步」。

**规则要求的是「跟踪并及时更新」，我只做了「列」这个前半段。**

**三时点，缺一不可**：

| 时点 | 动作 |
| --- | --- |
| 开始某项前 | 标记该项 `in_progress`（同一次回复内完成，不单独发一轮） |
| 每段轮询结束 / 阶段有变化 | 把已完成项改 `completed`，下一项改 `in_progress` |
| 全部完成后 | 传空数组清空清单 |

**两个可检验的硬约束**：

1. **同时 `in_progress` 的项 ≤ 1**。出现 2 个，说明上一次忘了收尾。
2. **清单里存在 `completed` 项时，必须有对应的实际产出**（文件、日志、命令输出）。
   没有产出就标完成，是谎报。

**为什么这三时点容易做到**：反正每段轮询都要向用户报进度，
顺手把 `todo` 一起更新只多一次工具调用，几乎零成本。
**真正的成本在「想起来」，所以把它绑在已有的汇报动作上，而不是当成独立任务。**

### 5.3 用进度看板替代「靠记性去读」

> 「记得去读」这个要求本身不可靠——写进规则当天就违反了两次。
> 因为读一次要主动发起工具调用，而等待期间我往往在忙别的或阻塞着。

**改成共享文件**：子代理写、主会话看一眼，绕开记性问题。
已实测：**子代理能写外部可读的文件**。

**子代理侧**（写进它的 prompt，这是硬要求）：

```
## 进度上报（必须做）
每完成一个步骤、或每次状态变化，立刻执行：
  sh scripts/watch.sh post "<任务名>" running "<一句话进展>"
结束时：
  sh scripts/watch.sh post "<任务名>" done "<结论：成败 + 关键数据>"
失败时：
  sh scripts/watch.sh post "<任务名>" failed "<原因>"
任务名与主会话给你的一致，不要自己改。
```

**主会话侧**：

```bash
aimax watch                # 列出所有子代理的最新进度
aimax watch show <任务名>   # 看某任务全部记录
sh scripts/watch.sh clear <任务名>   # 任务结束后清理
```

- 派子代理时，**prompt 里必须包含上面三条 watch 命令**，否则它不会写。
- 主会话等待期间，**每次自己做完一件事就顺手 `aimax watch` 看一眼**——
  这比 `task read` 轻，容易形成习惯。
- 任务结束后 `clear`，避免堆积。

**为什么不做到门禁里**：子代理的进度只存在于运行时，没有可离线检查的产物，
脚本无法判断「有没有汇报过」。看板是能做到的最接近的方案。

**已知局限**：看板文件权限为 600（仅 root 可读）。本环境全部操作以 root 运行，
不构成问题；若将来有非 root 消费方，需放宽到 644。

---

## 六、数据与迁移

### 6.1 Room 可空列不能加 defaultValue

> 2026-11-27 教训：给 `AgentMessageEntity` 加两个可空时间列时写成
> `@ColumnInfo(defaultValue = "0") val ttfbMillis: Long? = null`，装包后启动即崩：
>
> ```
> IllegalStateException: Migration didn't properly handle: agent_messages
> Expected: TableInfo { ... defaultValue='0' ... }
> Found:    ... defaultValue='null' ...
> ```

**原因**：`defaultValue` 会写进 Room 生成的 schema 期望；可空列的迁移通常写成
`ADD COLUMN x INTEGER DEFAULT NULL`，两边对不上，校验直接抛异常。

- 可空列**不加** `defaultValue`，迁移里用 `DEFAULT NULL`（或什么都不写）。
- 非空列才用 `@ColumnInfo(defaultValue = "0")` 配合 `DEFAULT 0 NOT NULL`。
- 改完实体**必须重新生成 schema json**（删掉旧的 → 跑 KSP），
  否则校验用的是上一次的 schema，本地测不出来、装包才崩。
- 装包前先比对 schema，见 4.5。

### 6.2 异步落库的数据，刷新事件必须覆盖所有终态

> 2026-11-27 教训：气泡统计行的「首 token」与「输出速度」时不时不显示，
> 而同样的消息展开后又能看到。根因是刷新只挂在 `LlmCallFinished` 上：
> 那个时刻 workflow 还在 finally 里算 reasoning plan，记录尚未落库，
> 补查 720ms 也可能等不到。而整轮结束的 `AgentEvent.Completed` **没有刷新**，
> 于是错过最后一次补正机会，右半边一直空着。

**判断标准**：如果一个 UI 值来自「另一次写库」，问三个问题：

1. **谁触发刷新**：是写入方回调，还是读取方轮询？两者时序无保证。
2. **有没有兜底终态**：轮次结束 / 页面恢复前台 / 切换会话，
   这三个时刻都是补刷的天然时机。**至少挂一个**。
3. **补查有上限吗**：退避重试要能停（本例最多 720ms），
   但「停了之后还要有一次终态兜底」，否则失败路径上永远不刷新。

正解：`Completed` 也调一次 `refreshSessionStats`（不带 `expectedCalls`，
直接读当前库），这样整轮结束时无论写没写进去都会再读一遍。

### 6.3 数据库迁移约定

Room（`feature/agent/data/local/database/AgentDatabase.kt` + 各 DAO），
迁移分两套，**一个版本只能二选一**：

- **文件式（默认）**：`core/db/MigrationLoader.kt` 读
  `app/src/main/assets/migrations/{VERSION}_description.sql`，
  由 `SqlScriptSplitter` 按语句切分（识别注释与字符串字面量，
  **字符串里可放心写 `;`**，不再需要 `char(59)` 绕行）；
  整段迁移包事务、任一条失败整体回滚，成功记入 `migration_history` 表。
- **AutoMigration**：纯 schema 变更（加列/建表/索引）可用
  `@AutoMigration(from = N-1, to = N)` 编译期自动生成，改 entity 忘写迁移会直接编译失败；
  含数据清理/重命名/改约束的版本必须走文件式。

**改 schema 三步**：

1. 递增 `AgentDatabase.kt` 的 `SCHEMA_VERSION`（当前 73）。
2. 文件式：在 `app/src/main/assets/migrations/` 新建
   `{VERSION}_description.sql`（如 `73_add_message_call_timing.sql`），**编号必须连续**；
   AutoMigration：加注解，保证 `to == SCHEMA_VERSION` 且 `from` 衔接文件式最大版本。
3. 写入 DDL/SQL，启动时自动执行并记入 `migration_history` 表。

**跨分支冲突硬规则**（RC/hotfix 与 `main` 并行推进时）：

- **发布即冻结**：已打 `v*` tag 的迁移文件内容与编号不可再改，补丁只能靠新增迁移修正。
- **合流后移**：RC/hotfix 若带数据库迁移，其迁移号一旦随 tag 发布即占用；
  合回 `main` 时，`main` 上所有编号 ≤ 已发布最大版本号的未发布迁移必须整体重编号
  到该上限之后（内容一字不改、编号连续），并同步递增 `SCHEMA_VERSION`。
  已发布号一律不可复用。
- **对账脚本**：`python3 scripts/check_migrations.py`（或 `./gradlew checkMigrations`）
  校验编号连续、SCHEMA_VERSION 一致、已发布迁移未被篡改/复用，**推送前必跑**；
  CI（ci.yml 与 android-release.yml）已在构建前挂载。

---

## 七、同步与发版

### 7.1 上游同步只用 merge

- remote 只保留 `origin`（自己）与 `upstream`（Nox）。
- 同步流程：

```bash
git fetch upstream
git log --oneline HEAD..upstream/main              # 看有什么
git diff --stat HEAD...upstream/main | tail -3    # 看规模
git merge-tree --write-tree --name-only HEAD upstream/main   # 预演冲突
git merge upstream/main -m "chore: 同步上游 Nox <短hash>（<标题>）"
```

- `app/build.gradle.kts` 必然冲突（上游硬编码版本号，我方用 git 派生）。
  **合并时一律保留我方的派生方案**——硬编码会让应用内更新永远失败（见 1.3）。

### 7.2 品牌层改名的边界

- 源码包名保留 `com.nox`，只改应用层品牌（`applicationId`、应用名、图标、链接）。
  **禁止全局替换 `com.nox`**。

### 7.3 发版

**版本号唯一事实源是 Git Tag / Commit，无需手写。**
`versionName` 由 `gitVersionName()` 解析（tag `v1.7.0` → `1.7.0`，
非 Tag 提交 → `1.7.0-dev.N+<hash>`）；`versionCode` 由 `gitCommitCount()` 递增。

**是否先发 RC**（靠 GitHub Release 分发且无灰度，发出去即终态，RC 是主要兜底）：

- **必须先发 RC**：含新功能或行为变化（定档 `x.Y.0`）；构建链路 / 签名 / flavor /
  CI 改动；容器镜像 / PRoot / ABI 改动。
- **可直接发正式**：仅纯文档 / typo / 资源文案（定档 `x.y.Z`）。
- **看改动面**：仅纯 bug 修复（定档 `x.y.Z`）小改直接正式，触碰启动或容器的仍先发 RC。

**步骤**：

0. **更新内置模型数据（仅打 Tag 前执行）**：
   `python3 scripts/update-models-dev-assets.py` 从 models.dev 刷新
   `app/src/main/assets/api.official.json`（只保留内置 12 个官方 provider、
   不引入新 provider，现有 provider 下可扩充模型与单价）。
   **该脚本只在打 Tag 发版前手动执行；日常提交 / 推 main 一律不跑**。
   **失败时脚本非零退出且不改快照——直接跳过此步发版，不要重试或手改文件**。
1. **在 GitHub Actions 页面手动触发 `android-release.yml`（workflow_dispatch）**，
   输入 `release_tag`（如 `v1.0.0`）。**不要本地打 tag 再 push**——
   本仓库是 fork，GitHub 不为 fork 的 tag push 触发 workflow，打了也不会跑。
2. CI 自己创建 tag 与 Release，并用输入的 tag 覆盖 versionName。
3. **真机装 RC 包**，至少跑通 AI 对话 + 终端 + 容器启动三条主线。
4. **有问题**：从该 RC Tag 拉 `hotfix/xxx` 修复（**勿从最新 `main` 或功能分支拉**，
   否则会把已合入的未发版功能带进修复包）→ 升 rc 序号打 Tag 重发 →
   修复合回 `main` 并推送 → 删 hotfix 分支。
   这是允许在非 `main` 分支打 Tag 的唯一例外。
   **无问题**：直接打正式 Tag（`v1.7.0`）转正。
5. **归档 Release 资产到 build-output（发版成功后必做）**：
   - 从 GitHub Release 下载 arm64 包，存到 `build-output/`
   - **必须重命名**为 `AiMax-arm64-v8a-<版本>-release-<摘要>-<日期>.apk`
     （CI 产物名是 `AiMax-arm64-1.0.3-20261124.apk`，不含 ABI 短横线形式、
     不含 release 标识与摘要，直接存会和本地包混不清）
     - `<摘要>` 取 Release 正文首句里的关键词，与历史包保持风格一致
     - `<日期>` 用 Release 的发布日期，与 CHANGELOG 的版本日期一致
   - **删除同版本的 debug 测试包**：正式包归档后 `AiMax-*-debug-*.apk`
     不应留在该目录，否则装机时容易拿错
   - **若历史版本缺 release 包**（只有 debug），一并从对应 Release 下载补齐
   - 校验：`aapt2 dump badging` 确认 versionCode / versionName，
     `apksigner verify --print-certs` 确认签名证书为 `CN=AiMax`
   - **按 Release 真实发布时间回填 mtime**：文件管理器按修改时间倒序排列，
     批量下载时 mtime 几乎相同，会出现「v1.0.2 排在 v1.0.3 前面」这类错序。
     逐个设为该版本的 `published_at`（GitHub API 返回 UTC，本地时区 +8）：
     ```bash
     touch -d "2026-11-24 09:14:20" "AiMax-arm64-v8a-1.0.3-release-xxx-20261124.apk"
     ```
     设完用 `ls -lt *.apk` 确认顺序为版本号从新到旧。
   - 门禁 `4d` 会检查「每个已发布版本都有 release 包」且「无 debug 残留」
   - 若 hotfix 带数据库迁移：迁移号随 tag 发布即冻结，合回 `main` 时
     `main` 上编号更小的未发布迁移必须后移（见 6.3），push 前先跑
     `check_migrations.py`。

### 7.4 PR 合并流程

**在本地验证完再推送，不用 `gh pr merge` 在远端直接合**
（绕过本地编译验证，且与本地在途提交分叉）。

1. **摸状态**：`git fetch origin` →
   `gh pr view <N> --json state,mergeable,mergeStateStatus,headRefName,changedFiles` +
   `gh pr checks <N>` → `git rev-list --left-right --count origin/main...main`。
   fork 来的 PR 的 Vercel 必报 `Authorization required to deploy`
   （`mergeStateStatus` 随之 `UNSTABLE`），属正常，只看 `Build & Test` 是否 pass。
2. **拉到本地**：`git fetch origin pull/<N>/head:pr-<N>`。
   勿用 `gh pr checkout`，它会改当前分支的跟踪关系。
3. **审查**：`gh pr diff <N> > /tmp/pr<N>.diff` 通读。
   **PR 描述与 CodeRabbit 结论都不算证据**，逐项落地核实：
   - 新引入的库在 `app/build.gradle.kts` 里是否已有
   - 新用的 `R.string.xxx` 在中英两份 `strings.xml` 里是否都存在
   - 调用的既有组件签名是否匹配；被改了签名的组件用 `rg` 找出全部调用点
   - 新交互是否复用既有实现
   - 安全面：可疑网络请求、凭据外发、命令拼接
   - 〈资产同步〉各项；含数据库迁移的 PR 必须跑 `check_migrations.py` 对账
   - 超出 PR 标题范围的改动记下来交用户定夺
4. **预演冲突**：`git merge-tree --write-tree --name-only main pr-<N>`。
   只输出一个 tree hash = 可干净合并；列出文件名 = 有冲突。
5. **临时分支合并**：`git switch -c merge/pr-<N> main` →
   `git merge --no-ff pr-<N> -m "Merge pull request #<N> from <owner>/<head-branch>"`
   `-m "<PR 标题>"`。
6. **冒烟 + 真机验证**：动了 UI 或交互的 PR 必须发 APK 给用户真机验证，
   **通过才继续**。
7. **单测 + 推送**：`git switch main && git merge --ff-only merge/pr-<N> &&
   git push origin main`。head commit 成为 `main` 祖先后 GitHub 自动标记 Merged，
   用 `gh pr view <N> --json state,mergeCommit` 核实。
8. **清理**：`git branch -d merge/pr-<N> pr-<N>`。不动 stash 与未跟踪文件。

**必须停下来问用户**：本地 `main` 有未推提交（推 `main` 会把在途提交一并带上去）／
预演有冲突／PR 含数据库迁移或构建、CI、签名改动／审查发现超范围改动或质量问题／
编译或单测失败。

### 7.5 Issue 审查

收到待评估的 issue（新功能 / bug 报告 / 改进建议）时，按以下顺序评估并输出审查报告：

1. **通读 issue**：提炼核心诉求、验收标准、所属模块（对照〈架构地图〉）与优先级；
   关联的讨论、PR、历史 commit 一并核实。
   **issue 里提出的实现方案只是作者的建议，不代表最优解，不得直接采纳**。
2. **阅读相关代码**：按 issue 提到的模块定位并阅读真实代码（`list` / `search` /
   `readFile`），确认描述是否属实、影响面多大。
   **陈述事实以核实过的代码为准，issue 作者的描述不算证据**。
   做法拿不准时用 `websearch` / `webfetch` 查官方文档、同类实现与社区实践。
3. **评估是否合适**：结合项目约束判断该改动该不该做——
   - 是否符合 feature-based 分层 + DDD 现有结构，是否重复造已有轮子；
   - 是否触碰硬约束（`targetSdk` 28、迁移编号连续、双语 strings.xml、
     `prompts/` / 文档同步等〈资产同步〉各项）；
   - 改动范围与风险：是否触及启动 / 容器 / 签名 / CI 等敏感面。
4. **平替方案**：不受 issue 提案的局限，以核实过的代码与查证资料为依据，
   给出至少一个替代实现并对比（实现成本、风险、维护性、对既有用户的影响），
   给出推荐结论；需要用户取舍时用选择题征询，别替用户拍板。
5. **输出报告**：以对话回复形式输出，包含：结论（采纳 / 拒绝 / 待定）、理由、
   相关代码位置（带行号链接）、方案对比、建议的下一步。
   报告不落盘，除非用户明确要求写文件。

---

## 八、UI 与文案

### 8.1 UI 开发：先取确定值，再用设计令牌

> 界面「简陋、拼凑感」几乎都不是审美问题，而是同一屏里混了多套尺寸：
> 12sp 与 15sp 并排、0.5dp 与 1dp 分隔线共存、24×24 与 16×16 图标混用。
> 这类问题代码审查看不出来，只有真机上才显得「不对」。

**动手顺序（缺一步就返工）**：

1. **有可参考的实现时，先读源码取确定值**
   图标几何、字号、行高、间距、圆角、颜色透明度，逐项从源码取，不靠目测。
   取不到的再自绘，但画布与线宽必须与既有图标体系一致。
2. **输出对照表给用户确认**
   列出「元素 / 当前值 / 目标值 / 来源」，用户确认后再动手。
   一次性改完同一区块的所有差异，禁止「改字号→等编译→改间距→等编译」的分批循环。
3. **用设计令牌，不写数值**
   - 尺寸与字体：`com.nox.core.theme.PanelTokens`
   - 卡片外观、悬浮与翻转定位：`com.nox.core.ui.AnchorPopup` / `PanelCard`
   - 分组四件套（图标 + 标题 + 分隔线 + 内容）：`com.nox.core.ui.PanelSection`
   - 键值行：`com.nox.core.ui.PanelValueRow`（内含 tnum 等宽数字与右对齐）
4. **一套界面只用一套图标体系**
   紧凑卡片内用 `PanelIcons` 的 16×16 / 1.35dp；不要把 24×24 / 2dp 的图标混进同一张卡。
5. **间距走阶梯**
   只用 4 / 6 / 8 / 10 / 12 / 14 / 16 / 24 dp。分组内 6dp，分组之间 14dp。
6. **交付前自己并排比对**
   出包 → 自己装上 → 截图 → 与参考实现或设计稿并排看，确认比例、留白、
   视觉重心都协调后再交付。只看代码或只看单个元素不算验证。

门禁 `scripts/check_ui_tokens.py` 会在提交前检查统计卡片类文件：
硬编码字号、混用图标体系、绕过 `PanelValueRow` 渲染数值都会直接拦下。

### 8.2 存量 UI 硬编码：明确不迁移，只保留显式豁免

> 决策日期 2026-11-27。此前一直把「迁移 107 处硬编码」列为待办，
> 每次看到都像是「该做但没做」。这里把结论定下来：**不做全量迁移**。

**现状**：39 个文件、约 107 处硬编码字号/行高，全部带 `ui-tokens-exempt` 标记，
`scripts/check_ui_tokens.py` 跳过它们。新文件不允许加标记。

**为什么不全量迁移**（三个理由，按权重）：

| 理由 | 说明 |
| --- | --- |
| **收益是内部整理** | 存量界面已经定型，迁移不改变观感，只统一内部写法 |
| **成本落在每次合并上游** | 上游近 30 天改了 8 次 `agent/presentation/component`，而待迁移文件里 `ChatHeaderComponents.kt`（5 处）、`ChatInputBar.kt`、`StatusBubbles.kt` 都是上游活跃文件。迁移后这些每次都可能冲突 |
| **迁移不是纯重构** | `13.sp` → `rowLabelSize`（12sp）会**真的变小**。107 处都要逐个真机验收 |

**采用的做法**：

- **存量保留豁免**，它是「被记录的技术债」，不是死角。
- **只迁移你实际要改的文件**——改到哪个顺手迁哪个，不专项重构。
- **新文件禁止豁免**，门禁已拦。
- **定期核对豁免数字**：`check_ui_tokens.py` 会比对注释里的「N 处」与实际数量，
  不符时警告（不拦，但债务规模必须可信）。

**什么情况下再考虑全量迁移**：

- 要做主题换肤 / 字号缩放（那时必须有统一令牌才能实现）；
- 某个界面确实排版混乱且用户反馈（局部修，改哪个修哪个）；
- **停止跟随上游**（不再合并 Nox 时冲突成本消失，可一次性清理）。

### 8.3 UI 组件优先用项目自建（硬规则）

- **输入框**：优先使用 `core/ui/AppTextField.kt`（及配套 `appTextFieldColors()`、
  弹窗专用 `dialogTextFieldColors()`），禁止在业务页面无故裸写带长下划线的原生
  `TextField`，禁止在各模块私自重复包装 `OutlinedTextField`。
- **开关**：一律使用 `core/ui/AppSwitch.kt`，禁止使用原生 M3 `Switch`。
- **模态底栏**：一律使用 `core/ui/AdaptiveModalBottomSheet.kt`
  （已集成平板自适应与 fling fix），禁止直接调用原生 `ModalBottomSheet`；
  长表单容器外层注意追加 `.imePadding()` 避让软键盘。
- **分组卡片与列表行**：优先复用
  `feature/settings/presentation/component/SettingsGroupComponents.kt` 中的
  `SettingsGroup`、`SettingsRow`、`SettingsDivider`、`SettingsGroupHeader`。
- **左滑删除**：一律使用 `core/ui/SwipeToDeleteRow.kt`。
- **主题与设计规范**：严格遵循 `core/theme/AIEditorTheme.kt` 的 `Spacing`、
  `Radius`（含 `Radius.mdLarge = 12.dp`）与 `MaterialTheme.semanticColors`，
  禁止随意硬编码非标魔数与色彩。

### 8.4 界面文案必须中英双语

- 用户可见文案一律进 `values/strings.xml`（中文）与 `values-en/strings.xml`（英文），
  **禁止在 `.kt` 里硬编码中文 UI 文案**。
- 命名用语义化英文小写下划线，跨页面复用的加 `common_` 前缀。
- 英文含撇号（`don't`）必须写成 `don\'t`，否则 `aapt2` 报
  `Invalid unicode escape sequence`。

### 8.5 改 UI 必须同步文档

新增页面、改交互、改文案 → 更新 `docs-site/docs/`；新增文档页还要加进
`docs-site/.vitepress/config.ts` 侧栏与 `guide/overview.md` 索引。

**资产同步（硬规则）**：

- **AI 工作流改动 → 同步 `app/src/main/assets/prompts/`**：工具增删改名、
  参数签名变化、agent 行为或提示词逻辑调整，都要更新 `prompts/` 下对应文件。
- **功能或工具变化 → 检查 `docs-site/docs/`** 是否有使用文档要更新。
- **提供商预设**：`data/providers.json` 是我们仓库维护的源文件，
  `app/src/main/assets/providers.json` 是随发版固化的内置兜底快照，
  **不要手改快照**。注意运行时拉的仍是官方仓库那份（见上一条），
  所以改 `data/providers.json` 只影响内置快照的生成与版本控制记录，
  不会立刻改变已装 App 的 provider 列表。
- **运行时数据源是官方仓库，不是我们的 fork**（2026-11-27 查证）：

  `RepoDataFetcher.DEFAULT_OWNER = "jieapi"`、`DEFAULT_REPO = "nox"` 是**硬编码常量**，
  6 个调用点无一传 `owner`/`repo`。所以 App 启动后拉的是
  `raw.githubusercontent.com/jieapi/nox/data/...`，与 `steveneng2020/AiMax` 无关。

  查证依据：`git ls-remote --heads origin data` 为空，`upstream` 有 `data`（`feda886`）；
  本地 `data/` 只有 `providers.json`，没有 `container-images.json`。
  仓库里的 `sync-container-images.yml` / `sync-models.yml` 带每日 cron，
  但 fork 的 workflow 默认禁用（见 1.1），从未成功跑过，也没建出 `data` 分支。

  **实务影响**：改了本地 `data/` 下的文件，App 读不到——它读官方仓库。
  这两个文件在本仓库的作用是「内置兜底快照的生成源」，不是「运行时数据」。

- **容器镜像目录由脚本生成，禁止手改**：`app/src/main/assets/container-images.json`
  是内置兜底快照，承载离线可用的版本号与 SHA-256 校验和，**发版前用脚本刷新**：

  ```bash
  python3 scripts/sync-container-images.py --out app/src/main/assets/container-images.json
  ```

  要增删发行版或改镜像源，改脚本里的配置或 `sources` 表，不要改生成结果。
  （这与 providers 快照「不维护」的策略刻意不同：镜像目录必须离线可用。）
- **更新日记必须内置，不能只靠网络**：`assets/changelog.json` 由 Gradle 任务
  `generateChangelog` 在构建时解析仓库根 `CHANGELOG.md` 生成。
  关于页先读内置（离线可读），联网成功再覆盖。
  GitHub API 匿名限流 60 次/小时，只走网络会导致断网/限流时显示「暂无发布记录」。

**文档目录约定**：`docs-site/docs/` 是文档唯一事实源，`guide/` 放功能说明、
`advanced/` 放环境搭建与进阶教程。构建时由 `syncAiDocs` task 复制到 `assets/docs/`，
AI 在容器内看到的是 `~/.nox/docs/{guide,advanced}/*.md`。
**面向用户书写**：讲清怎么做、会看到什么、出错怎么办；变量名、错误码、
内部实现路径属于 `prompts/`，别写进用户文档。

---

## 九、排查经验（每条都是实际踩过的坑）

**遇到同类问题时先对照，不要重新摸索。**

### 9.1 遇到问题必须找到根因，禁止猜测与退缩

- **禁止**在未定位根因前就改代码「试试看」。先用证据确认：读日志、查 API 返回值、
  对比实际文件、验证假设。
- **禁止**因为难就降低目标或绕过问题。例如「tag 不触发」不能以「fork 就是这样」收场。
- **禁止**在同一个问题上反复试错超过两轮。第二轮失败就停下来重新做假设。
- 定位到根因后，要**把根因和验证方式写进注释与文档**。
- 汇报时必须区分「已证实」与「推测」。推测要明说，不能当成结论。

**定位根因的四步法（缺一步就会返工）**：

> 2026-11-27 教训：一个「气泡右半边统计偶尔不显示」的问题改了三次才对。
> 前两次都在调「刷新时机」——加补刷、加长重试到 11.8 秒，都是治标。
> 真正的原因是我从没问过「这两个值分别存在哪儿、什么时候写」。
> 用户一句「左边那半为什么能立刻显示」，才逼出真相：**两个值分属两张表、分两次写**。

**① 复现**：先让问题稳定出现，否则无法判断修复是否有效。

- 不能稳定复现时，先想办法放大它（缩短/拉长触发条件、清空缓存、冷启动、换模型）。
- 记录**至少一次可复现的完整输入与输出**（截图、日志、数据库查询结果）。
- 没有复现方法就动手改，等于闭着眼改。

**② 定位**：问清「这个值从哪来、谁写的、什么时候写的」。

| 要问的 | 上面那次的具体答案 |
| --- | --- |
| 这个值存在哪张表/哪个缓存？ | token 在 `agent_messages`，ttfb 在 `llm_call_records` |
| 谁写的？在哪个协程？ | 前者 `persist` 同步写；后者 workflow `finally` 里异步写 |
| 两个写入有先后保证吗？ | 没有。这正是「先显示一半」的原因 |
| UI 读的是哪一份？ | 各读一半，所以不可能同时就绪 |

**③ 论证**：改这一处，为什么现象会消失？

- 必须能说清「改动 A → 因果链 B → 现象 C 不再出现」。
- 说不出因果链就说明还在猜。此时**不要出包**，继续找证据。

**④ 验证**：用 ① 的方法确认，而不是「装上去看看」。

- 优先验证**最坏条件**（这次是 2~3 秒的极短轮次，而非 8 分钟的长轮次——
  后者恰好能掩盖问题）。
- 修复后仍要跑一遍原来能复现的那条路径，不能只测新路径。

**代价对照**（这次实测）：跳过 ①②，多出两次错误修复、三次出包、约 40 分钟构建，
外加一轮真机验收。按四步走，同样的时间足够一次性做对。

### 9.2 真机问题先取证据，不要读自己的代码猜

**反面案例**：插件「分享到微信」失败，连续 5 轮都在改自己的 Intent（ClipData、MIME、
EXTRA_STREAM 形态、URI 归属、FileProvider vs MediaStore），每次都说「找到根因」，
每次都被打回。

**真正的证据链**：
- 微信侧 logcat → `ShareImgUI.onCreate` 后 **104ms** `onDetachedFromWindow`
- `dumpsys package com.tencent.mm` → 微信对 `application/*` 只注册 `ShareImgUI`
- **对照实验**：用系统「文件管理」把同一个 zip 分享给微信 → **同样失败**

结论：微信根本不接收通过系统分享（`ACTION_SEND`）传来的 zip，改我方代码完全无效。
最终方案是移除分享、改为导出到下载目录 + 提示用微信聊天窗口的 `+ → 文件` 发送。

**沉淀成规则**：涉及第三方 App 行为的问题，**先做对照实验**
（用别的应用 / 系统自带功能做同样的事）。只在真的看不到时才去猜，
且猜之前先想办法**把不可见变成可见**（加落盘日志、查系统状态）。

### 9.3 logcat 会丢日志，关键诊断必须落盘

**坑**：反复 `logcat -s PluginShare` 抓不到任何输出，误以为代码没执行。
实际是 **logcat 环形缓冲区只有 256KB**，被 MIUI 系统日志几秒内冲掉。

**做法**：需要事后排查的诊断日志一律双写——`Log.w` 给人看，
`FileLogger.w` 落盘可持久查看：

```
/storage/emulated/0/Android/data/<包名>/files/logs/log-<日期>.txt
```

用 Root 复制到 workspace 再 `grep`，比反复 `logcat` 可靠得多。

### 9.4 错误被静默吞掉 = 「点了没反应」，这是最难查的一类 bug

**反面案例**：已安装页点「更新」毫无反应。真因是 `install()` 失败时把错误写进了
`storeState.error`，但**只有商店详情页渲染这个错误**，已安装页没有——错误产生了却没人显示。

**做法**：
- 任何用户触发的异步操作，失败路径必须有**可见反馈**（Toast / 行内文案 / 日志），
  不能只 `runCatching {}.getOrNull()` 就完事
- `runCatching` 吞异常的地方，至少 `onFailure { FileLogger.w(...) }`
- 同一个状态（如 error）被多个页面消费时，确认每个消费方都渲染了它

### 9.5 「找到了根因」这句话必须有证据支撑

**规则**：说「根因是 X」之前，自查三点：

1. X 有**直接观测证据**吗（日志原文、错误码、返回值、对照实验）？
2. 修掉 X 之后，**现象消失**了吗？
3. 有没有可能是「X 确实有问题，但不是主因」？

三条都不满足时说「推测」，不要包装成结论。
反复宣称「重大突破」然后被现实打回，比承认不知道伤害大得多。

### 9.6 第三方 SDK/App 的组件注册表是重要的排查入口

排查 intent 类问题时，先看对方到底注册了什么：

```bash
dumpsys package <对方包名> | grep -A 8 "Activity Resolver Table"
```

能看到它声明了哪些 action / MIME / 组件。9.2 就是靠这个发现微信对 `application/*`
只有一个入口，从而确认换 MIME 不可能改变行为。

### 9.7 增量构建缓存损坏时，清目录比反复重试快

**坑**：改了代码后编译报 `error: cannot find symbol`，指向 KSP 生成的 Dagger
工厂类引用不存在的源码类（`TouchLockManager`、`AgentMessageDao` 等）。

**处理**：这是 KSP/Kotlin 增量缓存与源码不同步，不是代码问题。按顺序清：

```bash
rm -rf app/build/generated app/build/kspCaches app/build/kotlin
```

只清 `generated/` 不够，`kspCaches/` 里还留着增量状态，会继续报同样的错。

### 9.8 严格校验要区分「真不支持」与「编辑器辅助字段」

**坑**：第三方插件包 `plugin.json` 顶层带 `"$schema"`（JSON Schema 标准声明，
只给编辑器提示用，运行时无语义），被白名单判为未知字段，**整包装不上**，
表现为「安装包校验失败」。

**做法**：未知字段校验要判断字段性质——纯元数据/编辑器辅助字段应容忍，
真正不支持的字段才报错。一个无害字段不应放大成整包失败。

### 9.9 一次只改一个变量，否则无法归因

多个修复一起上，成功了不知道哪个起作用，失败了也不知道哪个有害。
9.2 之所以拖了 5 轮，很大原因是每轮同时改 2~3 处（MIME + ClipData + flags），
结果永远无法判断哪处有效。

### 9.10 自己的轮询命令会污染进程判断

> 2026-11-26 教训：用 `pgrep -f "GradleWrapperMain"` 判断构建是否在跑，
> 结果匹配到了自己写的等待循环（命令行里含这个字符串），
> 误判「构建已跑 20 分钟还没结束」，白等了 20 分钟。

- 判断进程用 `ps -ef | grep "[j]ava.*gradle"`，方括号让 grep 排除自身。
- 任何 `pgrep -f <字符串>` / `ps | grep <字符串>` 都可能匹配到发起查询的那个 shell。
- 更可靠的是查具体指标：产物文件 mtime 是否在变、`/proc/<pid>/stat` 的 utime 是否增长。

### 9.11 查宿主路径先看 mountinfo，不要瞎试

容器是 PRoot，宿主路径大多不可见。已知绑定：

```
/root/workspace  →  /storage/emulated/0/Download/AiMax/AiMax开发
/root/.nox       →  /data/user/0/com.aimax/files/nox
```

不确定时一条命令查清：

```bash
cat /proc/self/mountinfo | grep -E "bind"
```

**不要依次试** `/storage/emulated/0`、`/mnt/...`、`/data/local/tmp`：
它们在容器内都不存在，只会浪费时间。

---

## 十、附录

### 10.1 基本约定

- **永远使用中文回复。**
- 文件读写用已有的文件工具，不用 `cat` / `sed` / `echo >` 代替。
- Android 应用：Kotlin + Compose + Hilt + Coroutines/Flow，
  模块 `:app` / `:terminal-emulator` / `:terminal-view`。

### 10.2 架构地图

feature-based 分层 + DDD。入口 `AIEditorApp` 初始化 `FileLogger`、
`TerminalKeepaliveService`、`McpManager`。

- **`core/`**：跨 feature 基础设施 —— `db/`（含 `MigrationLoader.kt`）、`net/`、
  `theme/`、`ui/`、`util/`（含 `FileLogger`）。
- **`feature/`**（`app/src/main/java/com/nox/feature/`）：
  - `agent`：AI agent 核心 —— 提示词、工具注册与权限、MCP、provider 适配
    （`data/remote/` 下 `anthropic` / `openai` / `gemini`）。
  - `terminal`：终端与会话。本地模式 Termux 组件 + PRoot
    （`LinuxContainerEngine`）；远程模式 sshj。
  - `workspace`：工作区与 DocumentsProvider，远程走 `RemoteSftpFileAccess`。
  - `editor`：sora-editor 编辑器。`git`：Git 操作。`settings`：provider、日志、保活等设置。
  - `backup`：备份恢复与加密。`credentials`：凭据管理与注入容器。
- **远程 SSH 链路**：`RemoteSshConnection`（共享 sshj client）+ `RemoteSshEngine`
  （执行命令）+ `RemoteSftpFileAccess`（文件）+ `RemoteTerminalSessionManager`（终端）。
- **工具系统**：`feature/agent/domain/tool/` 下各工具经 `ToolRegistry` 注册，
  执行权限由 `ToolPermissionManager` 与 `ToolPermissionPolicyEngine` 管控。
- **MCP**：`feature/agent/domain/mcp/`，连接远端 server 并动态注册其工具。
- **DI**：Hilt，各 feature 自带 DI 模块。

### 10.3 开发流程速查

完整流程见技能 `aimax-dev-workflow`。速查：

```
aimax status → 拉上游 → 定位代码 → 改
  → aimax gate（敏感信息/迁移/品牌/编译/单测）
  → aimax apk → 真机验收 → 用户确认
  → commit → push → 发版
```

**关键判定**：编译通过 ≠ 完成。UI 改动必须出包给用户真机验证（见 4.1）。
