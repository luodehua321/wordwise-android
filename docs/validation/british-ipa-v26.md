# 英式学习者 IPA 规范与抽查（2.0.20）

本项目以牛津学习词典英语音标为参照，英式音保留 /əʊ/、/ɒ/、非卷舌等特征：car /kɑː/，teacher /ˈtiːtʃə/。音节辅音可以显式带弱读元音，miracle /ˈmɪrəkəl/。项目规范不等同每本词典的逐字转写。

原英音主要来自 ipa-dict en_UK / ipacards，其中包含 eSpeak 自动生成的音标；词库另含独立补充来源。原来源和 GPL-3.0 许可均保留。转换器只对匹配 eSpeak 来源的数据移动重音并将非重读 /ɐ/ 近似写成 /ə/，不按美式规则推断英音；其他来源只做安全的宽式符号归一。源本身为自动生成，音节划分及弱读处理也是近似，不能视为逐词人工审校。特殊和有歧义的符号保留原有读音信息，并列入 british-ipa-v26.json 复核。

对 one、once、plant、near、year 等核对过的常见词使用项目复核值；原本缺少英式音标的 1,096 个主词保持空白。表中为词库实际显示的首选英式读音，按牛津指南及下列剑桥词条抽查。student 显式保留弱读元音。

| 单词 | 英式 IPA |
| --- | --- |
| miracle | /ˈmɪrəkəl/ |
| apple | /ˈæpəl/ |
| car | /kɑː/ |
| bird | /bɜːd/ |
| teacher | /ˈtiːtʃə/ |
| cat | /kæt/ |
| dog | /dɒɡ/ |
| book | /bʊk/ |
| see | /siː/ |
| sheep | /ʃiːp/ |
| sit | /sɪt/ |
| cup | /kʌp/ |
| about | /əˈbaʊt/ |
| say | /seɪ/ |
| five | /faɪv/ |
| now | /naʊ/ |
| happy | /ˈhæpi/ |
| student | /ˈstjuːdənt/ |
| computer | /kəmˈpjuːtə/ |
| love | /lʌv/ |
| but | /bʌt/ |
| good | /ɡʊd/ |
| water | /ˈwɔːtə/ |
| food | /fuːd/ |
| pen | /pen/ |
| red | /red/ |
| sun | /sʌn/ |
| mother | /ˈmʌðə/ |
| man | /mæn/ |
| name | /neɪm/ |
| go | /ɡəʊ/ |
| one | /wʌn/ |
| once | /wʌns/ |
| plant | /plɑːnt/ |
| near | /nɪə/ |
| year | /jɪə/ |
| also | /ˈɔːlsəʊ/ |
| here | /hɪə/ |

参考：

- Oxford Learner’s Dictionaries 英语和学术词典音标指南：https://www.oxfordlearnersdictionaries.com/about/english/pronunciation_english
- Cambridge Dictionary：
  https://dictionary.cambridge.org/pronunciation/english/miracle ，https://dictionary.cambridge.org/pronunciation/english/one ，https://dictionary.cambridge.org/pronunciation/english/plant ，https://dictionary.cambridge.org/pronunciation/english/near ，https://dictionary.cambridge.org/pronunciation/english/year
- ipacards 对自动音标、eSpeak 和重音位置的说明：https://github.com/melissaboiko/ipacards/blob/master/deck_description.md

转换脚本：tools/convert_british_learner_ipa.py；复核表：tools/british_ipa_learner_overrides.json；原读音存档：tools/data/original-uk-pronunciation-v25.json.gz；校验：tools/test_british_learner_ipa.py。
