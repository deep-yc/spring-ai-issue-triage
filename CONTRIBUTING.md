# Contributing

这是一个个人项目，主要用来展示「用公开语料做 Java + Agent 工程」的完整链路。
欢迎提 issue 讨论，但不保证接受功能类 PR。

## 本地开发

```bash
# Java 服务
cd service
./mvnw verify            # 编译 + 单元测试
./mvnw spring-boot:run   # 需要 TRIAGE_LLM_API_KEY

# Python 工具
python -m compileall -q scripts
```

数据文件不在仓库里（见 `data/README.md`）。跑评测前先按那里的说明生成。

## 提交前

1. `cd service && ./mvnw verify` 必须通过
2. `python -m compileall -q scripts` 必须通过
3. 如果改了评测口径，在 `docs/adr/` 里加一条记录：为什么改、备选方案是什么、为什么没选

## 约定

- Java 用 4 空格缩进，Python 用 4 空格
- **`start.sh` / `start.ps1` / `start.bat` 必须保持纯 ASCII**：
  Windows PowerShell 5.1 在没有 UTF-8 BOM 时按 GBK 解码 `.ps1`，中文会导致解析失败；
  `cmd.exe` 同样按 OEM 代码页解码 `.bat`
- 新的评测结论请同时更新 README 的指标表和对应的 `reports/*.md`

## 关于「不要做什么」

- 不要把 `data/` 下的原始语料提交进来（30 MB+，可用脚本重新生成）
- 不要把 `.env` 提交进来
- 不要为了刷数字改评测集：任何口径变化都要新开一版并保留旧版
