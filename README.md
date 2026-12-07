# PhiPocket

PhiPocket（原 AeriPocket）是一款围绕日常预算和原创角色 phi 设计的 Android 记账软件。账本保存在本机，无需注册账号。

[下载正式版](https://github.com/twisee/AeriPocket/releases/latest) · [完整更新日志](CHANGELOG.md) · [问题反馈](https://github.com/twisee/AeriPocket/issues)

## 界面

![PhiPocket 五档预算首页和卡片](docs/images/phipocket-1.7.0.png)

截图使用合成演示金额，不含个人真实账单。

以下是旧版的操作示例。

| 全部消费占比 | 紧凑编辑 | CSV导出 | 使用帮助 |
| --- | --- | --- | --- |
| ![全部消费](docs/images/aeripocket-spending-154.png) | ![编辑](docs/images/aeripocket-edit-153.png) | ![导出](docs/images/aeripocket-export-153.png) | ![帮助](docs/images/aeripocket-help-153.png) |

## 功能

- 预算首页：人物按实际预算使用率每20%切换一档，保留已用比例、进度和金额。点击角色会有按压回弹，两片花瓣从触点附近飘落。提袋卡眨眼时只改变眼部，休息卡保持闭眼。
- 主题：以 phi 为主角，支持浅色、深色和多套强调色。
- 流水：按商户搜索全部历史，可叠加金额、日期、分类与收支筛选。搜索结果显示命中笔数和合计，支持临时排除部分记录后重新统计。
- 记账计算器：支持加减乘除。编辑已有账单时，可以点按金额中的数字定位光标，用计算器键盘插入、替换或删除数字。
- 概览：每日/月度方格、预算使用与全部消费切换；预算金额、圆环及进度统一排除不计预算项，全部消费占比包含这些支出。分类进度条沿用分类颜色，显示实际百分比及超支金额。5条及以内不吸顶，超过5条固定圆环、下方列表滚动。选中日/月后可跳转到对应流水。
- 账单导入与导出：支持微信、支付宝CSV/XLSX导入；按全部或日期区间导出通用CSV，原金额、退款和实付金额分列，其他软件需映射字段。
- 紧凑记账：日期和24小时时间可直接修改，多分类支持搜索；编辑页退款与删除在右上角，底部只有保存。统一账本，无需选择钱包。
- 商户归类：输入商户可沿用已保存分类，手动选择可作本次例外；仅主动勾选设为默认时更新规则和对应旧账。规则页显示真实关联账单数。
- 使用帮助：在「设置 → 帮助」中查看预算、退款、商户规则、CSV 和采集说明。
- 自动采集：沿用上游通知、支付页面等识别能力，权限需要用户主动开启，捕获数据在本机处理。

## 安装与升级

Android 8.0 及以上。最新版安装包为 `PhiPocket-1.7.0.apk`。[下载页](https://github.com/twisee/AeriPocket/releases/latest) · [更新说明](docs/releases/1.7.0.md)

正式版 1.7.0 沿用包名 `com.twisee.wallet.eco` 和原发布签名，可直接覆盖升级以保留本地账本。卸载应用会清除本地数据。CSV 可用于查看与迁移。

自动联网检查更新当前关闭，请通过本仓库的 Releases 获取 PhiPocket 安装包。

## 本地构建

需要 JDK 17、Android SDK 35 和 Build Tools 35.0.0。通过 `ANDROID_HOME` 或本机 `local.properties` 指向 SDK。使用仓库自带的 Gradle 8.10.2 Wrapper 构建。

```powershell
.\gradlew.bat :app:testDebugUnitTest :app:assembleRelease
```

生成APK：`app/build/outputs/apk/release/app-release.apk`。源码不包含本地签名文件；自行构建使用本机签名，无法保证与发布包覆盖兼容。

## 来源与许可

本项目直接基于 [ControlECO](https://github.com/ArrogHie/ControlECO) 定制，基线提交 `bd3152363c499bc6cb7453d73d2d146ccf78a0be`。保留上游贡献记录、[原项目说明](docs/UPSTREAM_README.md)及 [GPL-3.0许可](LICENSE)。定制说明与历史变更见 [README-CUSTOM.md](README-CUSTOM.md)。本项目使用 OpenAI Codex 辅助开发。

当前主题的 phi 为原创角色。仓库保留了早期版本的衍生主题素材，其原角色权利仍归相关权利人。

## 验证边界

发布前运行本地测试、Android Compose界面检查、Release构建与发布检查，具体结果附在每次Release的 `verification.json`。本地原生渲染不代替真实手机上的权限、通知兼容性和动画流畅度验证。
