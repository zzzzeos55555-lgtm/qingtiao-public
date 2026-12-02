# 轻跳 · 技术展示版

> 一个只在本机运行的 Android 开屏广告辅助跳过原型。  
> **不联网、不登录、不收款、不上传屏幕内容。**

## 这是什么

轻跳技术展示版是一个 Android 无障碍服务示例：在用户设置的检测窗口内查找屏幕上的“跳过”等关键词，命中后才尝试点击。

公开版从完整商业项目中剥离，移除了：

- 真实支付与订单系统
- Supabase 账号、会员和权益同步
- Cloudflare Worker 生产后端
- 生产环境配置与密钥
- 正式签名和商业发布配置

APK 的 `applicationId` 是 `com.qingtiao.showcase`，可以与正式版应用并存，避免覆盖正式安装包。

## 功能

- 仅识别到关键词后才允许点击
- 无障碍文字识别 + 本机 ML Kit 中文 OCR 兜底
- 自定义关键词
- 应用白名单
- 检测窗口 2–5 秒可调
- 本机跳过记录
- 所有配置和记录只保存在本机

## 隐私与网络

- Manifest 中**不申请 `INTERNET` 权限**
- 不包含账号、支付、广告 SDK、埋点或云端同步
- 屏幕内容不保存、不上传
- 关键词、白名单和跳过记录保存在本机数据库或 SharedPreferences

## 构建

前置条件：

- JDK 17
- Android SDK，包含所需的 compile SDK 和 platform tools
- 可访问 Gradle 依赖仓库

```powershell
.\gradlew.bat :app:assembleDebug --console=plain
```

构建后 APK 位于：

```text
app/build/outputs/apk/debug/app-debug.apk
```

运行单元测试：

```powershell
.\gradlew.bat :app:testDebugUnitTest --console=plain
```

## 安装与权限

应用需要用户手动开启：

1. 无障碍服务
2. 电池优化白名单
3. 部分设备还需要允许自启动

无障碍服务权限较高。请只安装你信任的构建，并在不需要时及时关闭服务。

## 技术结构

```text
MainActivity / Compose UI
    ├─ HomeScreen / KeywordsScreen / SettingsScreen
    ├─ PreferencesRepository
    ├─ Room: keywords + skip logs
    └─ AdSkipAccessibilityService
           ├─ L1 AccessibilityNodeInfo matching
           ├─ L2 ML Kit Chinese OCR
           └─ claimClick() foreground safety checks
```

核心安全规则：

- 没有命中关键词不得点击
- 点击前再次校验前台包名
- 检测窗口结束后不得继续操作
- 打开第三方 App 后持续进行 OCR/无障碍识别；第一次命中立即点击，并以该时刻为锚点，在约 200ms、400ms 进行第 2、3 次识别\n- 每次识别只有仍检测到关键词才允许再点击；任意一次未检测到关键词立即结束
- 白名单应用始终跳过

## 非目标

这个仓库不是可直接收费运营的 ToC 产品，也**不提供真实支付能力**。

如果你要制作商业版，请使用独立的私有仓库，并单独完成：

- 支付资质与收款合规
- 隐私政策、用户协议和退款政策
- 应用签名与发布流程
- 第三方平台条款评估
- 后端鉴权、限流和数据保护

## 许可证与品牌

本仓库采用 **Source-Available Noncommercial License**：源码可见，但**不是 OSI 定义的开源项目**。禁止商业使用、收费分发和冒用官方身份。

- [许可证](LICENSE)
- [免责声明](DISCLAIMER.md)
- [品牌与商标说明](TRADEMARK.md)
- [安全说明](SECURITY.md)
- [第三方组件](THIRD_PARTY_NOTICES.md)

修改版必须使用不同名称、图标和包名，并明确标注“非官方版本”。任何人不得在该代码基础上以“轻跳”官方名义添加支付码、收款页面或商业服务。
