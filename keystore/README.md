# 固定签名密钥库

`observer.keystore`（PKCS12）是随仓库提交的**调试密钥库**，用于给两个模块的
release APK 提供跨版本一致的签名，让后续构建可以直接覆盖安装，不需要先卸载。

- storeType: PKCS12
- storePassword / keyPassword: `xpengobserver`
- alias: `observer`
- 有效期至约 2056 年

**为什么可以公开**：这是调试密钥，不是发布签名。本项目只做个人旁听工具侧载，
不上任何应用商店；泄露的唯一影响是「别人也能签出与你签名一致的 APK」，
对该场景没有实际风险。若将来要正式发布，请换用私有保管的正式签名密钥。
