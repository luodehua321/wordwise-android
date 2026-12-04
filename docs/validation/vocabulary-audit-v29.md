# 全词库结构扫描与重点复核（2.0.23）

对 28,167 个词条遍历检查了中文释义、例句中英文、音标格式和来源一致性，以及派生词、词形变化、易错词字段的空值、重复、乱码与部分交叉关系。自动规则只负责发现候选，并不能判断全部上下文、中文释义、音标或词族关系是否正确；本次并未对全库逐条进行专业人工审校。

本轮明确修订：移除 81 条错误或仅重复词头而不说明原形的词形记录，包括 her → hering、them → thems 等；补充 be 的 am、are、were，get 的 gotten，lie 的 lied，并对 lie 的 lay、lain 标明“躺／位于”的含义。保留 read 的同形过去式和 sheep 的单复数同形等有效情况。

修正两处将 ex-husband 误译为“前男友”的例句；将 11 对实际需区分发音的词从“同音对照”修正为易错辨析，例如 discuss/discus、differ/defer、insight/incite。根据词典参考调整 what、when、which 的常用美式首选读音，同时保留其他来源中的有效变体。

原始词形、例句翻译、音标及关系说明保存在 tools/replaced_content_v29.json，明确修订依据及例词保存在 tools/content_review_v29.json。完整自动扫描结果和候选清单位于 vocabulary-audit-v29.json。

当前扫描仍有 454 组高相似度例句候选、42 条音标字符串不完全相同的“同音对照”候选、34 条否定句译文候选。它们可能是合理变体、弱读或表达差异，不能仅凭规则认定为错误。另有 862 个词缺英式音标、4,668 个词没有例句、2,840 条英文例句缺中文。

音标参考：

- https://dictionary.cambridge.org/pronunciation/english/what
- https://dictionary.cambridge.org/pronunciation/english/when
- https://dictionary.cambridge.org/pronunciation/english/which
