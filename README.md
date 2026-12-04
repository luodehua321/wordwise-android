<div align="center">
  <img src="docs/brand/wordwise-icon.svg" width="112" alt="知词 Wordwise Logo" />
  <h1>知词 · Wordwise</h1>
  <p><strong>每天多认识一点世界。</strong></p>
  <p>一款完全离线的 Android 英语词汇学习应用，以连续学习、自适应复习和语境理解为核心。</p>
  <p>Android 8.0+ · Kotlin · Jetpack Compose · Room · 28,043 词</p>
</div>

![知词品牌设计](docs/brand/preview.png)

## 为什么做知词

打开就能开始，学完一个词自然进入下一个。知词不设置每日词数上限，也没有账号、广告或签到任务。你可以用几分钟认识几个新词，也可以在状态好的时候持续学习；应用根据本机作答记录安排复习，帮助你把注意力放回单词本身。

当前应用版本 **2.0.35**，词库内容 **33**、运行格式 **V06**（统一二进制缓存）。当前共收录 **28,043 词**（其中学习词头 26,710 词，非词头检索词形 1,333 词），1—8 级学习词头已 100% 覆盖例句。详见 [v33 词库核查数据](docs/validation/vocabulary-v33.json)。

## 功能

| 功能 | 使用体验 |
| --- | --- |
| 连续学习 | 不设每日上限；先判断认识程度，再展开释义和词汇资料 |
| 自适应学习流 | 新词与到期复习词都可用时，复习比例随积压与近期表现自动在 25%–55% 间调节（默认 35%）；新词按上下两级对称距离加权抽取 |
| 起点校准 | 首次通过 20 个词校准起点，之后仅由独立新词首次回答持续调整内部等级（单题最多变化 0.16 级） |
| 间隔回顾 | 认识后复习间隔按 1 小时 → 1 天 → 3 天 → 7 天 → 14 天 → 30 天 → 60 天 → 90 天拉长，不认识 5 分钟后重新进入复习 |
| 易错词管理 | 按巩固情况查看易错词，支持标记已学会、撤销和继续复习 |
| 词汇详情 | 美式 / 英式音标、离线语音朗读、中文释义、例句、搭配、词形、派生、同义、易错及形近对照；缺项如实留空 |
| 本地统计与备份 | 保存学习记录、专注学习用时、连续学习天数与个人水平；支持离线 JSON 备份导出与导入恢复 |
| 交互设置 | 支持口音选择、系统语音状态检测、声音与触感反馈设置 |
| 离线隐私与许可 | 无需登录；不申请网络权限；学习记录存于本机，无广告或分析 SDK；应用内可随时查看开源许可与声明 |

内部 1—10 级用于安排学习顺序，**不等同于 CEFR、考试分数或标准化语言能力认证**。

## 词库实际覆盖

以下数字取自当前随包词库及来源清单；“覆盖”指至少收录一项，不代表逐条人工审核。

| 内容 | 覆盖词数 |
| --- | ---: |
| 总词数（学习词头 / 非词头检索） | 28,043（26,710 / 1,333） |
| 至少一个例句 | 23,708 |
| 至少一条双语例句 | 21,856 |
| 美式音标 | 28,043 |
| 英式音标 | 27,275 |
| 搭配 | 10,262 |
| 派生与词族 | 15,736 |
| 词形变化 | 18,333 |
| 同义关联 | 16,047 |
| 易混与形近对照 | 13,380 |

全库仍有 **4,335 个词缺例句**（学习词头均集中在 9—10 级，1—8 级学习词头已 100% 覆盖例句）、**2,668 条例句缺中文**（涉及 2,117 词）以及 **768 个词缺英式音标**。例句默认最多显示两句，优先显示双语句对。部分公开学习内容来自基于维基词典的模型扩写数据，词条保留来源与生成性质说明。实际覆盖与来源以 [随包来源清单](app/src/main/assets/dictionary_sources.json) 及 [v33 覆盖报告](docs/validation/vocabulary-v33.json) 为准。

## 界面预览

现有功能截图采集于此前版本，画面中的应用内图标可能仍为旧版；本次图标以顶部品牌图为准。

<p>
<img src="store/screenshots/marketing/01-learn.png" width="30%" alt="连续学习" />
<img src="store/screenshots/marketing/02-reveal.png" width="30%" alt="释义与例句" />
<img src="store/screenshots/marketing/03-mistakes.png" width="30%" alt="易错词" />
</p>

## 下载安装

在 [GitHub Releases](https://github.com/luodehua321/wordwise-android/releases) 下载 APK，适用于 Android 8.0 及以上（通用 ABI）。覆盖更新需使用相同签名；本项目本地交付包延续原证书。

## 构建与运行

需要 **JDK 17 或兼容版本**、Android SDK Platform 35、Build Tools 36.0.0 和 Python 3.9+。Gradle Wrapper 为 8.13，Java/Kotlin 字节码目标为 17。界面采用 Jetpack Compose，最低 Android 8.0（API 26），默认构建通用 APK（支持 arm64-v8a / armeabi-v7a / x86_64 等架构）。

1. 用 Android Studio 打开项目，配置 Android SDK，或在本机创建 `local.properties`：

   ```properties
   sdk.dir=/your/path/to/Android/sdk
   ```

2. 构建调试包并运行现有单元测试：

   ```sh
   ./gradlew :app:testDebugUnitTest :app:assembleDebug
   ```

3. 生成启用 R8 和资源压缩的构建：

   ```sh
   ./gradlew :app:assembleRelease
   ```

首次构建会自动用 `tools/prepare_vocabulary.py` 从已提交的词库 JSON 和 Room schema 生成 SQLite 与二进制缓存；此步骤无需网络、仅使用 Python 标准库。首次下载 Gradle 和 Android 依赖仍需要网络。可用 `-PpythonExecutable=/absolute/path/to/python3` 指定 Python。

APK 位于 `app/build/outputs/apk/`。本地整理后的安装包位于被 Git 忽略的 `dist/`。Release 启用 R8 与资源压缩，安装包约 **19 MB**；运行 SQLite 约 34.9 MB，统一二进制缓存约 12.2 MB，来源署名单独保存。

**签名与覆盖安装：** 正式 Release 构建会优先读取本机 `keystore.properties`（或环境变量 `WORDWISE_RELEASE_STORE_FILE` / `WORDWISE_RELEASE_STORE_PASSWORD` / `WORDWISE_RELEASE_KEY_ALIAS` / `WORDWISE_RELEASE_KEY_PASSWORD`）中的私有发布签名，密钥文件与配置均已加入 `.gitignore` 不会上传。若需要为早期调试证书签名的旧设备构建覆盖安装包，可显式传入 `-PlegacyDebugSigning=true`；新设备或换用正式签名时，可在旧版「我的 → 本地备份与恢复」中先导出 JSON 备份，安装正式版后再一键导入恢复。

## 词库维护和验证

`app/src/main/assets/vocabulary.json` 是当前权威词库。单词 ID 与学习记录关联，请勿随意改动。修改后重建缓存，并校验数据一致性：

```sh
python3 tools/prepare_vocabulary.py
python3 tools/prepare_vocabulary.py --check
python3 tools/check_prepared_binary.py
python3 tools/test_vocabulary.py
```

现有 Android 回归测试位于 `app/src/androidTest/`，有可用设备或模拟器时运行 `./gradlew :app:connectedDebugAndroidTest`。详细数据工具说明见 [tools/README.md](tools/README.md)。

## 项目结构

```text
app/
  src/main/java/…/       Compose 界面、学习调度、本地数据库与反馈
  src/main/assets/       词库、来源、署名和许可证
  src/main/res/          Android 图标与界面资源
  src/test/              JVM 单元测试
  src/androidTest/       设备回归与性能测试
  schemas/               Room 数据库迁移 schema
  build.gradle.kts       构建、签名回退和词库预处理
docs/
  brand/                 Logo SVG、PNG、设计说明和预览
store/                   商店文案、隐私政策草稿与界面素材
tools/                   词库处理、审计、设计与截图工具
```

## Logo

新标志以翻开的书页表达知识，以中央留白表达连续阅读，以琥珀色书签表达“记住一个词”。叶绿 `#126B5D`、米白 `#FFF9EC`、琥珀 `#F4BB54` 三种纯色构成全部视觉，无渐变或阴影。提供 SVG、PNG、Android 自适应及单色主题图标，详见 [品牌说明](docs/brand/README.md)。

## 代码与数据许可

- **应用代码**：采用 **GNU General Public License v3.0 (GPL-3.0-or-later)** 开源发布，完整许可文本见根目录 [LICENSE](LICENSE)。完整对应源码（含词库处理脚本与原始英式音标快照）托管于本公开仓库 `https://github.com/luodehua321/wordwise-android`。
- **词库数据**：汇集 ECDICT、ipa-dict、WordNet / Open English WordNet、Tatoeba / ManyThings、NGSL、中文维基词典与 Open Dictionary 等公开来源，并包含项目原创修订。不同部分分别适用 MIT、BSD、WordNet 条款、CC BY、CC BY-SA、CC0 与 GPL-3.0 等许可；**不能把整套词库统一视为 MIT**。

- [完整来源与哈希清单](app/src/main/assets/dictionary_sources.json)
- [随包许可证及署名](app/src/main/assets/dictionary_licenses.txt)（应用内「我的 → 开源许可与声明」可直接查阅）
- [英国音标独立来源和 GPL 说明](app/src/main/assets/british_ipa/SOURCE-NOTICE.txt)
- [隐私政策](store/privacy-policy.md)
