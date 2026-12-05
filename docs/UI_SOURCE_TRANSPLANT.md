# UI 源码移植记录

本文记录本项目对外部开源 Android 项目的源码移植。这里的“移植”指将可复用的源码文件或组件实际复制到本仓库，再按本项目的数据模型、导航和交互接口进行适配；不是只看截图重画。移植不等于隐去来源，原作者版权声明、许可证和必要的 NOTICE 必须保留。

## 已确认的目标仓库

### BVD（此前误认，现已更正）

- 正确项目： [KafuuNeko/BiliDownload](https://github.com/KafuuNeko/BiliDownload)
- 应用名称：BVD
- Android 包名：`cc.kafuu.bilidownload`
- 许可证：GNU GPL v3
- 本次核验时 GitHub 仓库约 600+ stars（星数会变化）；F-Droid 将应用名称列为 BVD。源码检索固定版本：`1394ef677295840e954f1cc8385ef931eaa23fc6`。
- 不要与 [Polaris1949/BVD](https://github.com/Polaris1949/BVD) 混淆。后者是零星的 Python 命令行脚本，不是用户所说的 Android BVD。本项目此前把它当成目标 BVD，是错误的。

优先检查的 BVD 源码入口：

| 能力 | BVD 源码 |
| --- | --- |
| Compose 主题 | `app/src/main/java/cc/kafuu/bilidownload/common/core/compose/theme/Theme.kt` |
| 顶部栏 | `app/src/main/java/cc/kafuu/bilidownload/feature/compose/views/AppTopBar.kt` |
| 内置播放器与控制层 | `app/src/main/java/cc/kafuu/bilidownload/feature/compose/layout/MediaPlayerLayout.kt` |
| 视频/音频流选择对话框 | `app/src/main/java/cc/kafuu/bilidownload/feature/viewbinding/view/dialog/BiliPartDialog.kt` |
| 格式/编码选择对话框 | `app/src/main/java/cc/kafuu/bilidownload/feature/viewbinding/view/dialog/ConvertDialog.kt` |
| 对话框布局 | `app/src/main/res/views/dialog/layout/dialog_bili_part.xml`、`dialog_convert.xml` |

BVD 是下载器，不提供与 PiliPlus / bilimiao 相同的完整 B 站视频评论、投币、相关推荐客户端页面。因此不能把它描述成评论区 UI 的来源。

## 其他 UI 来源

| 项目 | 仓库 | 本项目重点检查范围 |
| --- | --- | --- |
| PiliPlus | https://github.com/bggRGjQaUbCoE/PiliPlus | 视频详情页、评论列表/楼中楼、相关推荐、视频互动、弹窗 |
| bilimiao2 | https://github.com/10miaomiao/bilimiao2 | Compose 视频详情、评论列表、回复交互、视频信息分区 |
| BiliTools for Android | https://github.com/happycola233/BiliTools | 下载解析页、画质/格式选择、下载任务卡片、设置与弹窗；触摸反馈源码 `app/src/main/java/com/happycola233/bilitools/ui/PressFeedback.kt`、模态入口 `ui/AppDialogs.kt`、表面层级 `ui/theme/AppSurfaces.kt` |
| BVD | https://github.com/KafuuNeko/BiliDownload | 播放器控件、流选择、格式选择、主题与通用组件 |

## 许可证与来源要求

- BVD 使用 GPL-3.0；移植其代码时保留原作者版权与许可证声明，并在本仓库保留本文件及对应 NOTICE。分发包含 GPL 覆盖代码的组合程序时，按 GPL-3.0 履行对应源码提供、许可证和修改标识义务。
- 已核验 PiliPlus（`bggRGjQaUbCoE/PiliPlus`）、bilimiao2（`10miaomiao/bilimiao2`）和 BiliTools（`happycola233/BiliTools`）仓库根目录的 LICENSE 均为 GNU GPL v3 文本；具体文件的版权头、第三方子目录和资源授权仍需逐文件检查。
- 不删除或伪装上游版权信息。可以对移植代码做结构、命名、配色、布局、动效和交互调整，使 BiliDl 形成自己的产品设计，但不能把他人代码改写成“本项目原创”。
- 图片、图标、字体、动画和其他非源码资源单独核验授权；源码许可证不自动覆盖所有第三方资源。

## 移植状态与验收

当前已完成目标仓库身份纠错和源码入口核验。实际移植已落地两项：① BVD 的 `AppTopBar.kt` 结构移入 `BvdTransplantedTopBar.kt` 并替换视频详情页顶部栏，增加本项目的“更多”操作；② BiliTools 的 `PressFeedback.kt` 交互源驱动绘制逻辑移入 `BiliPressFeedback.kt`，并应用到播放页 Tab 与五个互动操作区。适配版用本项目锁定的 Compose 动画 API，保留按压覆盖层不改变布局尺寸的机制。BVD 播放器控制层、流选择弹窗、PiliPlus/bilimiao 评论列表和相关推荐组件仍在移植中，不能把清单误读为全部完成。后续每个移植提交必须记录：
1. 上游仓库、固定 commit SHA、原始文件路径和许可证；
2. 本仓库落地路径、修改范围及适配原因；
3. 是否保留原文件头、LICENSE/NOTICE；
4. 编译、单元测试、Lint、真机交互和视觉验收结果。

验收重点对应当前反馈：封面与头像实际加载、触摸区域和 ripple、评论分页/回复/发送、相关推荐 API 与卡片、纯白选择弹窗、播放页与评论区分区，以及 Debug/Release APK 的实际体积。没有真机结果时不得标记为设备验证通过。
