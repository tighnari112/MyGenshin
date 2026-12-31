# Changelog

All notable changes to **MyGenshin** will be documented in this file.

## [1.0.0] - 2026-12-31

### Added
- **COUI-Kit 17.0.2 原生设计系统**：全面接入 ColorOS 17 凝光液态玻璃悬浮底栏、渐进模糊顶栏、弹性按压与跟手柔光、7 种元素主题色及 MiSans / Google Sans Flex 字体组合。
- **今日便笺与本地提醒**：实时推算原粹树脂、洞天宝钱、参量质变仪（含离线冷却预测）与探索派遣，支持本地 WorkManager 定时提醒、每日天赋/武器副本养成匹配、国服活动倒计时与自动签到。
- **角色 Box 与 Enka 展柜体检**：支持米游社角色同步与 Enka.Network 免登录展柜查询，内置圣遗物有效词条评分、交互式换装伤害模拟器与 1080px 练度长图导出分享。
- **离线优先全量图鉴与养成计划**：集成 Yatta 与 Snap.Metadata，支持角色/武器/圣遗物检索、等级与天赋倍率计算、多目标养成计划与树脂排程。
- **AI 原神助手与生成式 UI（GenUI）**：
  - 内置 10+ 主流与免费额度 OpenAI 兼容服务商预设（含硅基流动、智谱、魔搭、Gemini、OpenRouter、Groq、Cerebras、NVIDIA NIM、AMD Token Factory 等）；
  - 集成 QuickJS-NG 原生本地计算沙箱与流式对话前台保活，支持正文内嵌交互式 GenUI 卡片、全屏钉选工具箱、离线 KaTeX 数学公式与 Mermaid 图表渲染、正文实体直达图鉴。
- **抽卡分析、旅行者札记与祈愿规划**：支持国服通行证多方式登录一键获取抽卡记录、UIGF v4/v3/v2 导入导出、多维流水筛选与欧气战报长图；支持月度原石/摩拉札记分析与海报分享；支持抽卡预算与蒙特卡洛概率模拟。
- **安全与备份**：Android Keystore（AES-256-GCM）本地加密存储敏感凭据、禁用云端敏感数据备份、脱敏 JSON 备份与原子合并恢复。
- **自动化发布流程**：新增 GitHub Actions Release 工作流，支持标签自动校验、单测、正式签名构建与 SHA-256 发布。
