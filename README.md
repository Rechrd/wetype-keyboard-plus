# WeType Keyboard Plus

**微信输入法实体键盘增强** 是一个面向微信输入法 4.0.2 的 libxposed API 102 Xposed 模块（包名 `dev.rechrd.wetypekeyboardplus`）。

它将实体键盘 / 桌面模式下的候选栏调整为更接近电脑端微信输入法的样式，并补充左 Ctrl 语音输入胶囊。

## 功能

- 实体键盘候选栏缩放至 65%
- 连续曲率圆角（包括单行绿底候选与展开列表）
- 轻阴影、无硬描边
- 保持原有候选、数字选词、翻页、展开逻辑
- 不改变软键盘
- 长按左 Ctrl 唤起语音输入，屏幕中间下方显示绿色律动胶囊
- 不读取、不保存输入内容

## 环境要求

- Android 9+（设备实际要求以微信输入法为准）
- 支持 libxposed API 102 的 LSPosed
- 微信输入法 4.0.2（`versionCode 60201`）
- 构建环境：JDK 17+、Android SDK（compileSdk 36）

## 构建

```bash
./gradlew :app:assembleDebug
```

产物位于：

```text
app/build/outputs/apk/debug/app-debug.apk
```

## 使用方式

1. 在支持 API 102 的 LSPosed 中启用本模块。
2. 作用域只勾选「微信输入法」，不要勾选微信或系统框架。
3. 重启微信输入法进程或设备，然后用实体键盘输入测试。

也可以使用支持 libxposed API 102 的免 root 内置打包方案（例如 NPatch 这类 LSPatch 兼容分支），将模块 APK 内嵌到微信输入法安装包中。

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
