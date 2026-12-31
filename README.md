# WeType Keyboard Plus

**微信输入法实体键盘增强** 是一个面向微信输入法 4.0.2 的 libxposed API 102 Xposed 模块（包名 `dev.rechrd.wetypekeyboardplus`）。

它为实体键盘提供桌面样式候选栏、悬浮操作胶囊和快捷输入面板。

## 功能

- 实体键盘候选栏缩放至 65%，单行和展开列表采用统一样式，保留数字选词和翻页。
- 连接实体键盘时默认收起软键盘，点击操作胶囊的键盘图标可恢复上次使用的软键盘形态。
- 操作胶囊提供中英文切换、符号、表情、语音、手写找字、文件传输、常用语、剪贴板和设置入口。单按 Shift 也可切换中英文。
- 符号、表情、剪贴板和常用语使用独立悬浮面板。剪贴板支持拆词，手写候选可直接插入当前输入框。
- 实体键盘模式下，剪贴板文本或图片、验证码和隔空传送邀请可显示为带快捷键提示的浮窗，接收进度也可在输入框旁查看。
- 设置页可调整工具栏展开行为、平滑圆角、V 模式、语音快捷键和 macOS / Windows 键位提示样式。

## 环境要求

- Android 9+（设备实际要求以微信输入法为准）
- 支持 libxposed API 102 的 LSPosed
- 微信输入法 4.0.2（`versionCode 60201`）
- 构建环境：JDK 17+、Android SDK（compileSdk 37）

## 构建

```bash
./gradlew :app:assembleDebug
```

产物位于：

```text
app/build/outputs/apk/debug/app-debug.apk
```

## 使用方式

1. 从 [GitHub Releases](https://github.com/Rechrd/wetype-keyboard-plus/releases) 下载并安装插件 APK，再在支持 API 102 的 LSPosed 中启用本模块。
2. 作用域只勾选「微信输入法」，不要勾选微信或系统框架。
3. 重启微信输入法进程或设备，然后用实体键盘输入测试。

## 开源协议

本项目依据 [Apache License 2.0](LICENSE) 授权，Copyright 2026 Rechrd。

## 开源引用

候选栏、绿底候选与展开列表的持续曲率圆角几何移植自 [Kyant0/Shapes](https://github.com/Kyant0/Shapes)，Copyright 2026 Kyant，依据 Apache License 2.0 授权。

完整许可证见：

```text
app/src/main/assets/licenses/Kyant0-Shapes-LICENSE.txt
```

## 交流

QQ 群：`422052732`

点击链接加入群聊【Rechrd】：<https://qm.qq.com/q/o3FEWbkb8k>

## 免责声明

本项目为非官方第三方模块，与腾讯 / 微信输入法官方无关。项目仅用于学习与个人使用，请遵守相关软件许可与当地法律法规。
