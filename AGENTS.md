## Agent skills

### Issue tracker

Issues and specs live as local markdown files under `.scratch/`. See `docs/agents/issue-tracker.md`.

### Triage labels

The five canonical triage roles use their default label strings (`needs-triage`, `needs-info`, `ready-for-agent`, `ready-for-human`, `wontfix`). See `docs/agents/triage-labels.md`.

### Domain docs

Single-context layout: `GLOSSARY.md` and `docs/adr/` at the repo root. See `docs/agents/domain.md`.

## 提交规则

代码提交只能由用户手动操作。AI 助手不得执行 `git commit`、`git push` 或任何改写提交历史的操作；每次实现完成后，只需将建议的 commit 信息（标题与正文）提供给用户，由用户自行提交。
