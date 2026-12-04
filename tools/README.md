# 项目工具

当前应用 2.0.35，词库内容版本 33，共 28,043 词。以 `app/src/main/assets/vocabulary.json` 和 `dictionary_sources.json` 为当前权威状态。

v21 维护入口：`extract_bilingual_corpus_v21.py` 抽取不足两句的双语候选，`complete_content_v21.py` 应用补充、等级修订与形近词清理。输入含机器扩写语料，逐句保留来源。修订和剩余缺项位于 `docs/validation/content-v21.json` 与 `content-gaps-v21.json`；被替换的旧例句归档于 `tools/replaced_examples_v21.json`。

v23 复核入口：`apply_content_review_v23.py` 应用明确的词义修正和项目原创双语语境。来源及替换前记录分别保存在 `content_review_v23.json` 和 `replaced_content_v23.json`；数据缺口见 `docs/validation/content-gaps-v23.json`。

v24 例句补充入口：`apply_content_v24.py`，原创双语材料和既有例句翻译保存在 `authored_examples_v24.tsv`、`authored_translations_v24.json`，替换前原文归档于 `replaced_content_v24.json`。

v25 美式学习者音标使用 `convert_american_learner_ipa.py` 从固定 CMUdict 音素和重音生成，项目复核例外在 `american_ipa_learner_overrides.json`。

v26 英式学习者音标使用 `convert_british_learner_ipa.py` 按来源处理重音和音标符号，例外和原读音分别保存在 `british_ipa_learner_overrides.json` 和 `data/original-uk-pronunciation-v25.json.gz`。完整词库旧版重建器输出原音标，必须依次运行美式、英式转换并重建缓存；旧版英式写入器会拒绝覆盖 v26。复核范围和保留的特殊符号见 `docs/validation/british-ipa-v26.json`。

v27 内容修订入口：`apply_quality_v27.py`，原创例句和译文修正在 `example_quality_v27.tsv` 与 `translation_fixes_v27.json`；替换前内容与来源归档于 `replaced_content_v27.json`。英式音标按已记录的英国拼写对应和词典核对补充，映射为 `british_spelling_aliases_v27.json`、`british_pronunciation_review_v27.json`。

v28 内容补充入口：`apply_content_v28.py`，原创例句、审查替换、逐句翻译与释义修订分别保存在 `authored_examples_v28.tsv`、`reviewed_replacements_v28.tsv`、`translations_v28.json`、`translations_extra_v28.json`、`translations_level6_v28.json` 和 `meaning_fixes_v28.json`；原内容和署名保存在 `replaced_content_v28.json`。

v29 全库扫描及明确修订入口：`audit_and_repair_v29.py`；修订依据、原值和自动候选分别保存在 `content_review_v29.json`、`replaced_content_v29.json` 和 `docs/validation/vocabulary-audit-v29.json`。

v30 词头、中文和词性扫描入口：`audit_lexical_v30.py`，复核表与原值分别保存在 `lexical_review_v30.json` 和 `replaced_lexical_v30.json`，自动候选见 `docs/validation/lexical-audit-v30.json`。

v31 双语内容入口：`apply_content_v31.py`；AI 辅助例句、译文、释义修正与原内容归档分别保存在 `authored_examples_v31.tsv`、`translations_v31.json`、`meaning_fixes_v31.json`、`replacements_v31.json` 和 `replaced_content_v31.json`。

## 日常入口

```sh
python3 tools/prepare_vocabulary.py          # 从当前词库生成数据库与二进制缓存
python3 tools/prepare_vocabulary.py --check  # 逐项核对缓存、schema 和哈希
python3 tools/check_prepared_binary.py       # 独立二进制解码校验
python3 tools/test_vocabulary.py             # 词库回归测试
```

以上步骤仅使用 Python 标准库，无需下载原始词典。Android 的 preBuild 自动执行缓存生成任务；Git 不提交可重建的数据库与二进制。

## 内容修订和审计

`authored_*`、`*_corrections*`、`internal_content_*` 和 `public_*` 是有来源、审核依据或历史哈希引用的输入，保留原名称，以免破坏重放和署名。

`apply_*`、`complete_*` 和 `build_vocabulary.py` 多为特定阶段的写入器；不要按文件版本号依次执行。旧写入器可能覆盖当前内容或元数据。优先维护当前权威 JSON，按需审查对应脚本再执行。当前缓存格式为 V06（LINGOV06），Room schema 为 4；以生成脚本和随包元数据为准。

`audit_vocabulary.py`、`audit_levels.py`、`review_vocabulary.py` 提供专项审计；需要的外部源和参数以脚本帮助或文件头为准。原始输入的许可位于 `licenses/`，发布资产另有完整来源清单。

## 本地保留但不上传的源快照

`data/*.jsonl.gz`、`data/*.zip`、`data/public_ipa_v15/` 下的原始全量 IPA TXT/TSV、`data/open-dictionary-v2.0-matched.json` 和 `data/v209-*` / `v210-*` 以及 `data/public_ipa_v15/kaikki/` 的逐词下载缓存是大型原始快照、阶段备份或可再获取的缓存，保留本机且通过根 `.gitignore` 排除。当前应用构建不需要这些文件。从零重做上游抽取时，需要从 `dictionary_sources.json` 和相关脚本记录的固定来源重新获取，并核对哈希。

## 设计与商店素材

```sh
python3 -m pip install -r tools/requirements-design.txt
python3 tools/generate_app_icon.py
python3 tools/build_store_assets.py
```

Logo 输出在 `docs/brand/`，安卓图标同步写入 `app/src/main/res/`。商店截图取自 `store/screenshots/raw/`；生成工具需要 macOS 系统中文字体，不会重新采集功能截图。`capture_store_flow.py` 用于设备截图，`measure_android_runtime.py` 用于独立模拟器性能采样。

运行库由 `prepare_vocabulary.py` 对源JSON执行字段白名单投影，来源署名写入独立的GZIP JSONL文件 `vocabulary_credits.dat`；更改运行布局时须同步更新格式版本及升级标记。检查：`python3 tools/prepare_vocabulary.py --check`、`python3 tools/check_prepared_binary.py`。详见 `docs/validation/RUNTIME-v2.0.13.md`。
