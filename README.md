<p align="center">
  <img src="assets/app_icon.png" width="108" height="108" alt="MyGenshin App Icon" />
</p>

<h1 align="center">MyGenshin</h1>

<p align="center">
  <strong>原生 Android 原神全功能助手</strong><br/>
  纯客户端架构 · ColorOS 17 凝光视效（COUI-Kit） · 本地 AI 沙箱与生成式 UI
</p>

<p align="center">
  <a href="https://github.com/tighnari112/MyGenshin/releases/latest">
    <img src="https://img.shields.io/github/v/release/tighnari112/MyGenshin?style=flat-square&color=4F7CFF&label=Release" alt="Latest Release" />
  </a>
  <a href="https://github.com/tighnari112/MyGenshin/actions/workflows/release.yml">
    <img src="https://img.shields.io/github/actions/workflow/status/tighnari112/MyGenshin/release.yml?style=flat-square&label=Release%20CI" alt="Release CI" />
  </a>
  <img src="https://img.shields.io/badge/Android-12%2B%20(API%2031%2B)-3DDC84?style=flat-square&logo=android&logoColor=white" alt="Android 12+" />
  <img src="https://img.shields.io/badge/Kotlin-2.5.0-7F52FF?style=flat-square&logo=kotlin&logoColor=white" alt="Kotlin 2.5" />
  <img src="https://img.shields.io/badge/UI-COUI--Kit%2017.0.2-00A6FB?style=flat-square" alt="COUI-Kit 17.0.2" />
  <a href="LICENSE">
    <img src="https://img.shields.io/github/license/tighnari112/MyGenshin?style=flat-square" alt="License" />
  </a>
</p>

---

## 简介

**MyGenshin** 是一款面向原神（国服 / 米游社）玩家的 **原生 Android 开源助手**，采用 **100% 纯客户端架构**（无任何自建中转后端），基于 Jetpack Compose 与 [COUI-Kit](https://github.com/ItosEO/COUI-Kit)（ColorOS 17 凝光液态玻璃设计语言）打造，融合实时便笺、角色展柜评分、全量离线图鉴、抽卡与札记分析，以及具备本地 QuickJS 计算沙箱与交互式 GenUI 的 AI 原神助手。

### 下载安装

- 前往 [**GitHub Releases**](https://github.com/tighnari112/MyGenshin/releases/latest) 下载最新的 `MyGenshin-v*.apk`（附带 `.sha256` 校验文件）。
- **系统要求**：Android 12+（`minSdk = 31`），推荐 Android 14+（API 34+）以体验完整实时背景模糊、凝光悬浮底栏与跟手柔光动效。
- **架构支持**：`arm64-v8a` / `x86_64`。

---

## 核心功能

| 导航模块 | 核心能力 |
|---|---|
| **今日** | 实时原粹树脂、洞天宝钱、参量质变仪、探索派遣推算与离线本地提醒；每日天赋/武器秘境匹配养成计划；国服活动倒计时与米游社自动签到 |
| **角色** | 米游社角色 Box 同步 + **Enka.Network** 免登录 UID 展柜查询；圣遗物有效词条与双暴自动评级；交互式**圣遗物换装伤害模拟器**；1080px 典藏练度长图导出与分享 |
| **图鉴** | 集成 **Yatta** 与 **Snap.Metadata** 的离线优先全量图鉴；角色/武器/圣遗物详情、等级与天赋倍率计算、养成计划与树脂排程、COUI 原生弹性 `SearchBar` 检索 |
| **助手** | **AI 原神配队与养成顾问**：内置硅基流动、智谱、魔搭、Gemini、OpenRouter、Groq、Cerebras、NVIDIA NIM、AMD Token Factory 等主流与免费额度 OpenAI 兼容预设；支持 **QuickJS 原生计算沙箱**、实时交互式 **GenUI 卡片**（可钉选到全屏工具箱）、离线 **KaTeX / Mermaid** 渲染与正文图鉴直达 |
| **我的** | **抽卡分析**：国服通行证扫码/短信/密码/Cookie 登录一键同步、UIGF v4/v3/v2 导入导出、多维流水筛选、月度趋势图与 1080px 欧气战报长图；**旅行者札记**月度原石/摩拉来源分析与月报海报；**祈愿规划**蒙特卡洛抽数概率模拟；深浅主题、7 元素强调色、自定义字体（MiSans / Google Sans Flex）与脱敏备份恢复 |

---

## 隐私与安全设计

- **零自建后端**：所有米游社、Enka.Network、图鉴及 AI 模型请求均由设备直连官方或用户自行配置的服务端，不经任何第三方中转。
- **硬件级凭据加密**：米游社 Cookie / SToken 与 AI API Key 均通过 **Android Keystore（AES-256-GCM）** 加密存储于本机，不写入云端备份（`android:allowBackup="false"`），导出备份 JSON 自动剔除所有敏感凭据。
- **WebView 与脚本沙箱隔离**：极验与登录 WebView 禁用跳转逃逸并销毁时清理 Cookie / WebStorage；AI 本地工具调用与 GenUI 计算运行在受内存与超时限制的 QuickJS 沙箱内，写操作（保存配队 / 修改养成计划）需用户明确指令授权。

---

## 项目架构

采用多模块 Clean Architecture + 单向数据流（UDF：`Screen` / `Route` / `ViewModel`）：

```text
MyGenshin
├── app/                     # 应用入口、5-Tab COUI 悬浮底栏、导航动效、仓库实现、WorkManager / 前台保活
├── core/
│   ├── model/               # 纯 Kotlin 领域模型、伤害/词条/抽卡/祈愿/养成/树脂确定性计算引擎
│   ├── designsystem/        # GsTheme（包装 CouiTheme）、元素与星级色板、字体系统、凝光模糊与弹性动效
│   ├── ui/                  # 100% Native COUI-Kit 公共组件与 1080px 离屏长图导出器
│   ├── database/            # Room 本地缓存、DataStore 偏好与 Android Keystore 加密存储
│   ├── network/             # 米游社协议与 DS 签名、Enka/Yatta/Snap 客户端、OpenAI SSE 流式解析与上下文预算器
│   ├── ptc/                 # QuickJS-NG JNI 原生沙箱、本地工具注册与写权限策略
│   └── genui/               # 生成式 UI 协议校验、增量状态仓库、Canvas 图表与 L1/L2 交互渲染器
└── feature/
    ├── today/               # 今日便笺、每日秘境匹配与活动日历
    ├── box/                 # 角色 Box、Enka 展柜体检与换装伤害模拟器
    ├── wiki/                # 全量图鉴、角色/武器详情与养成计划
    ├── assistant/           # AI 对话、上下文选择器、离线 KaTeX/Mermaid 富文本与钉选工具箱
    └── profile/             # 账号管理、抽卡分析、旅行者札记、祈愿规划、AI 服务商与外观设置
```

### 核心技术栈

| 领域 | 技术选型 |
|---|---|
| 语言与构建 | Kotlin `2.5.0` · Gradle `9.7.1` · AGP `9.5.3` · KSP `2.3.16` |
| UI 与动效 | Jetpack Compose BOM `2026.12.00` · [COUI-Kit `17.0.2`](https://github.com/ItosEO/COUI-Kit)（无 Material 3 依赖） |
| 数据与网络 | Room `2.8.5` · DataStore `1.3.0` · OkHttp `5.5.1` · Coil `3.7.0` · WorkManager `2.10.1` |
| 本地计算与富文本 | QuickJS-NG（NDK `28.2` + CMake `3.22.1`） · 离线 KaTeX · 离线 Mermaid |

---

## 本地构建与自动化发布

### 环境要求

- **JDK 21**（推荐使用 Eclipse Temurin 21）
- **Android SDK**：`platforms;android-37.2`、`build-tools;36.0.0`、`ndk;28.2.13676358`、`cmake;3.22.1`

### 本地编译与测试

```bash
# 运行全仓 13 个模块单元测试
ANDROID_HOME=/path/to/Android/Sdk ./gradlew testDebugUnitTest :core:model:test --no-daemon

# 构建 Release APK（未配置 keystore.properties 时回退 debug 签名）
ANDROID_HOME=/path/to/Android/Sdk ./gradlew :app:assembleRelease --no-daemon
```

如需本地正式签名，可在仓库根目录创建未追踪的 `keystore.properties`（或设置环境变量 `MYGENSHIN_KEYSTORE_PATH` / `MYGENSHIN_KEYSTORE_PASSWORD` / `MYGENSHIN_KEY_ALIAS` / `MYGENSHIN_KEY_PASSWORD`）：

```properties
storeFile=/absolute/path/to/mygenshin-release.jks
storePassword=YOUR_STORE_PASSWORD
keyAlias=mygenshin
keyPassword=YOUR_KEY_PASSWORD
```

### GitHub Actions 自动构建 Release

仓库已内置 [.github/workflows/release.yml](.github/workflows/release.yml)，在配置好 `KEYSTORE_BASE64`、`KEYSTORE_PASSWORD`、`KEY_ALIAS`、`KEY_PASSWORD` 四项 Repository Secrets 后：

```bash
git tag v1.0.0 && git push origin v1.0.0
```

推送任意 `v*` 标签（或在 Actions 页面手动触发 `workflow_dispatch`）即可自动完成静态红线检查 → 全量单测 → 正式签名打包 → `apksigner` 验签 → 生成 SHA-256 → 发布 GitHub Release。

---

## 致谢

感谢以下优秀的开源项目与社区数据服务：

- [COUI-Kit](https://github.com/ItosEO/COUI-Kit) — ColorOS 17 凝光 Compose UI 组件库
- [Enka.Network](https://enka.network/) — 原神公开角色展柜数据服务
- [Project Amber / Yatta](https://gi.yatta.moe/) & [Snap.Metadata](https://github.com/DGP-Studio/Snap.Metadata) — 原神图鉴与元数据
- [UIGF-org](https://uigf.org/) — 统一可交换抽卡记录标准
- [QuickJS-NG](https://github.com/quickjs-ng/quickjs) · [KaTeX](https://katex.org/) · [Mermaid](https://mermaid.js.org/)

## 免责声明

本项目为个人开发的非商业开源粉丝工具，与米哈游（miHoYo / HoYoverse）无任何官方关联。《原神》相关的所有游戏名称、角色、图标与游戏数据版权均归米哈游所有。请合理遵守各数据源与平台的使用条款。

## 开源协议与联系方式

- **License**: [MIT License](LICENSE)
- **Author**: [@tighnari112](https://github.com/tighnari112)
