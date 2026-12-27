# COUI-Kit 17.0.2 组件接入清单

## 版本依据

项目使用 Maven 构件 `io.github.itoseo:coui:17.0.2` 和同版本的 `coui-icons`。核对 API 时，以 Gradle 实际解析的 AAR 及 [17.0.2 源码包](https://repo.maven.apache.org/maven2/io/github/itoseo/coui/17.0.2/coui-17.0.2-sources.jar) 为准。

本次提供的本地源码检出在 `v17.0.3-alpha2`。其中的 `Chip`、`CouiChipDefaults` 和 `CouiTextKind.Chip` 在 17.0.2 发布包中不存在。项目使用 17.0.2 原生 `ChipTab` 与 `ChipTabRow`，未复制预发布版源码，也未升级依赖。

## 原生组件

| 入口与场景 | COUI-Kit 组件 | 接入要点 |
| --- | --- | --- |
| MainShell 五个主标签 | Scaffold、NavigationBar | 无参三主体渲染器保持在切页外。17.0.2 左右附件均为空时仍预留两侧共 136.dp，宿主测量补回该宽度。标签、选中指示、拖动、按压和显隐均由组件处理。 |
| 今日、角色、我的和二级页 | Scaffold、LargeTopAppBar、TopAppBarButtonGroup、TopAppBarButton | 原生滚动行为绑定当前列表，标题继承 LocalCouiTextStyle，不添加返回箭头。 |
| 图鉴 | CollapsingTopAppBar、SearchBar、FloatingToolbar | 顶栏与搜索共享搜索状态，原列表参与折叠。对比工具栏随选择模式显隐，另显示业务计数和提示。 |
| 助手 | TopAppBar、MessageInputBar、Fab | 输入使用 TextFieldState。添加上下文、参数、发送或停止分别接入三个动作槽，键盘提交与主按钮共用处理函数。Fab 返回会话底部。 |
| 筛选、日期、等级、详情标签、GenUI 选项 | ChipTab、ChipTabRow、SegmentedControl | 可取消或多选使用独立标签，单选长列表使用滚动标签行，固定等宽选项使用分段控件。玻璃标签从独立不透明兄弟节点取样。 |
| 操作按钮与图标 | Button、Icon、Text | 主操作、次操作、透明操作使用原生样式。圆形纯图标按钮无内部留白。 |
| 设置、角色与材料列表 | Group、Item、Divider、Group.footer | 组自身负责外边距。多行设置组首尾额外 2.dp 计入内容边距和最小高度，保留整行点击热区。 |
| 设置与表单 | Menu、Switch、Slider、TextField、UnderlinedTextField | 下拉行使用菜单锚点，开关共用行交互源，服务商名称与地址使用下划线输入。 |
| 选择与进度 | Checkbox、RadioButton、ProgressBar | GenUI 复选框和上下文选择使用复选框，游戏角色、模型和会话使用单选标识。确定进度使用原生进度条。 |
| 对话框与底部面板 | Dialog、InputDialog、SingleChoiceDialog、LoadingDialog、BottomSheet | 重命名、GenUI 长选项、备份处理分别使用专用对话框。浮层由可见状态驱动，窗口源在应用根部提供。已有独立纵向滚动的面板关闭内置滚动。 |
| 纵向滚动 | couiVerticalScroll、rememberCouiOverscrollEffect | 普通滚动容器和两处 LazyColumn 均使用独立回弹实例。 |

## 保留的实现与兼容范围

- API 34 以下、降低视觉特效或浮动渲染器不可用时，五标签栏保留同槽位的可访问降级布局及 COUI 导航反馈。消息输入使用原生 TextField 和 Button，芯片与图标操作使用 Button。SearchBar 在 API 31–33 有原生填色路径。API 34 以上的 SearchBar 内部自行创建双主体渲染器，宿主提前检查同类渲染器能否创建。
- 17.0.2 的 Text 采用预设文字类型。GsText 为富文本、自定义字重与字体、排版回调和换行参数保留 BasicText，默认内容色从 CouiTheme.contentColor 继承。按钮、设置行和面板标题直接使用原生 Text。
- 17.0.2 的 ProgressBar 接收确定进度。无确定值的行内进度，以及 API 31–32 的确定进度，保留 Canvas 绘制。
- 星级与元素头像、树脂环、队伍及角色网格、静态业务徽章、消息气泡、图表与富文本、二维码、验证码、卡片导出和 WebView 交互内容需要领域数据或自定义绘制。可点击的自定义卡片和内容区域使用 COUI 按压或光效。横向表格及图片手势保留各自的交互方式。
