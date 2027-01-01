# WeType Keyboard Plus

**微信输入法实体键盘增强**为使用实体键盘的 Android 手机和平板提供桌面样式候选栏、可拖动的操作胶囊和快捷输入面板。第二版支持独立插件和免插件整合包两种安装方式。

## 下载与安装

| 安装包 | 适用情况 | 环境要求 |
| --- | --- | --- |
| [独立插件 APK](https://github.com/Rechrd/wetype-keyboard-plus/releases/download/v2.0.2/WeTypeKeyboardPlus-2.0.2.apk) | 保留已有的官方微信输入法 | 微信输入法 Android 4.0.2（`versionCode 60201`），支持 libxposed API 102 的 LSPosed |
| [免插件整合 APK](https://github.com/Rechrd/wetype-keyboard-plus/releases/download/v2.0.2/WeType-4.0.2-Integrated-WeTypeKeyboardPlus-2.0.2.apk) | 一次安装微信输入法和实体键盘增强功能 | Android 9+、ARM64，无需另装插件或 LSPosed |

[2.0.2 发布说明与校验值](https://github.com/Rechrd/wetype-keyboard-plus/releases/tag/v2.0.2) · [所有发行版](https://github.com/Rechrd/wetype-keyboard-plus/releases)

安装**独立插件**后，在 LSPosed 启用模块，作用域仅勾选「微信输入法」，然后重启输入法进程或设备。

安装**整合版**后，在 Android 系统设置中启用并选择微信输入法。整合版保留官方包名 `com.tencent.wetype`，由本项目独立签名，无法覆盖官方版或第一版的旧签名整合包，也无法与它们同时安装。卸载已有版本会移除该应用的本地数据。第二版整合包已在 Android 16 ARM64 模拟器上验证安装、唤起输入法和加载内置模块，各机型及语音、联网服务尚未逐项验证。

## 第二版功能

- **桌面候选栏**统一了单行和展开列表的样式，保留数字选词和翻页。连接实体键盘时默认收起软键盘，点胶囊里的键盘图标可恢复上次用过的软键盘形态。单按 `Shift` 可切换中英文。
- **操作胶囊**可以保持展开，也可以在空闲时收成圆钮。符号和表情按分类在浮窗内浏览，剪贴板与常用语支持点按或用方向键选择，剪贴板还可用 `Tab` 拆词。
- **手写找字**可以在屏幕上书写，点候选字直接插入当前输入框。**语音输入**支持点按启动和按住说话，可分别配置快捷键，默认按住左 `Ctrl` 说话。
- **实时提示**在实体键盘模式下显示剪贴板文字、图片预览、验证码与隔空传送邀请。可按浮窗底栏提示操作，接收文件时可在浮窗查看进度。
- **插件设置**可以调整工具栏行为、平滑圆角、V 模式、语音快捷键和 macOS / Windows 键位提示。整合版可在微信输入法主页点「实体键盘增强」打开设置。独立插件可从「微信输入法实体键盘增强」应用打开设置。

## 快捷键

开启 **V 模式**后，在没有正在编辑的拼音时可以快速连按 `V` 和数字，也可以按住 `V` 再按数字，立即执行对应操作。单按 `V` 可展开胶囊查看数字提示。

| 数字 | 操作 | 数字 | 操作 |
| --- | --- | --- | --- |
| `1` | 唤出软键盘 | `6` | 手写找字 |
| `2` | 切换中英文 | `7` | 打开微信输入法的文件传输页 |
| `3` | 符号 | `8` | 常用语 |
| `4` | 表情 | `9` | 剪贴板 |
| `5` | 启动语音输入 | `0` | 打开微信输入法设置 |

| 实时提示 | `Tab` | `Enter` | `Esc` |
| --- | --- | --- | --- |
| 剪贴板文字 | 拆词 | 键入 | 取消 |
| 剪贴板图片 | 保存到相册 | 键入 | 取消 |
| 隔空传送邀请 | 接收 | | 拒绝 |
| 验证码 | | 键入 | 取消 |

## 构建独立插件

需要 JDK 17+ 和 Android SDK Platform 37。

```bash
./gradlew :app:assembleDebug
./gradlew :app:testDebugUnitTest :app:lintDebug
```

调试 APK 位于 `app/build/outputs/apk/debug/app-debug.apk`。

## 开源协议

本项目依据 [Apache License 2.0](LICENSE) 授权，Copyright 2026 Rechrd。

- 连续曲率圆角几何来自 [Kyant0/Shapes](https://github.com/Kyant0/Shapes)，Copyright 2026 Kyant，依据 [Apache License 2.0](app/src/main/assets/licenses/Kyant0-Shapes-LICENSE.txt) 授权。
- 整合版的加载器来自 [NPatch v1.1.0](https://github.com/7723mod/NPatch/releases/tag/v1.1.0)，其[对应源码](https://github.com/7723mod/NPatch/tree/5f616ca57b4a9180e406be91d4d8a5b9576ba731)依据 [GPL-3.0](https://github.com/7723mod/NPatch/blob/5f616ca57b4a9180e406be91d4d8a5b9576ba731/LICENSE) 授权。

## 交流

[加入 QQ 群 422052732](https://qm.qq.com/q/o3FEWbkb8k)

## 免责声明

本项目为非官方第三方模块，与腾讯 / 微信输入法官方无关。项目仅用于学习与个人使用，请遵守相关软件许可与当地法律法规。
