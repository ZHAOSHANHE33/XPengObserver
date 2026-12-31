# 我的小鹏（XPengObserver）

面向小鹏车主 **旁听模式** 的只读车辆状态查看器。Jetpack Compose + [COUI-Kit](https://github.com/ItosEO/COUI-Kit)（ColorOS 17 凝光视效）全新重写，与「小鹏友」`com.logiconsole.xpcarinfo` 共存，包名 `com.zhaoshanhe.xpengobserver`。

> **非官方项目声明**：仅供个人学习与自用，与小鹏汽车无任何关联。本应用**不含任何车控指令**，MQTT 客户端只保留 CONNECT / SUBSCRIBE / 状态查询 PUBLISH / PINGREQ。

## 能力边界（与「小鹏友」的差异）

- ✅ 保留：桥凭据读取（ContentProvider）、MQTT 只读订阅、能量卡 / 车身状态 / 胎压 / 定位遥测、充电状态与本地充电历史、**充电 Live Updates（Android 16+ 流体云胶囊 + 进度轨，从小鹏友平移，数据源升级为 MQTT 状态流直采）**、随壁纸取色（Material You）、深浅色跟随系统
- ❌ 删除：AI 助手、手表 Gateway、全部蓝牙（钥匙 / 靠近解锁 / 直线召唤 / 蓝牙私桩）、手机号登录、远程查看 RTMP、自带字体、检查更新、桌面小组件、ADB 推装

## 三方共存原理

```
官方 App（com.xiaopeng.mycarinfo）
   │  MQTT clientId: xmart:app:<uid>:…:com.xpengmobile
   │
   ├─ XPengLsposedBridge（LSPosed 模块，v1.1.0，旁路观察凭据）
   │      └─ ContentProvider + 显式广播 → 小鹏友 / 我的小鹏
   │
   ├─ 小鹏友 clientId 后缀 :com.logiconsole.xpcarinfo:passive
   └─ 我的小鹏 clientId 后缀 :com.zhaoshanhe.xpengobserver:passive
```

三个会话各自独立（MQTT clientId 不同），broker 视为三个独立连接，**互不踢线**；凭据轮换时三方各自断线重读桥凭据、各自恢复。

## 模块

| 模块 | 说明 |
|---|---|
| `:app` | 我的小鹏（Compose + coui 17.0.3 + coui-material3，minSdk 31 / targetSdk 37） |
| `:bridge` | XPengLsposedBridge v1.1.0——在 v1.0.8 基础上把新包名加入 Provider 白名单与凭据广播 |

## 构建

全程 GitHub Actions：推送 tag `v*` 自动出 Release；任意 push 产出 artifact。

工具链：Gradle 9.6.0 / AGP 9.4.1 / Kotlin（AGP 内置）2.4.20 / compileSdk 37.2 / JDK 21。

```bash
gradle :app:assembleRelease :bridge:assembleRelease
```

> **签名说明**：CI 用运行时自动生成的 debug keystore 签名 release。跨次构建签名不同，重装新构建前需先卸载旧版（本应用定位一次性工具，不考虑升级链路）。

## 安装步骤

1. 安装 `bridge-*-release.apk`，在 LSPosed 中启用「小鹏 MQTT 旁听桥」，作用域勾选官方小鹏 App，重启官方 App。
2. 打开一次官方 App（让桥抓到凭据）。
3. 安装 `app-*-release.apk`（与官方 App、小鹏友共存）。
4. 打开「我的小鹏」，等待自动连接；首次 VIN 由第一条下行帧自举，也可在设置页手动指定。
