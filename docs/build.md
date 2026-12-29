# 本地构建

[返回首页](../README.md)

## 测试

在仓库根目录使用 JDK 17 运行以下命令。测试覆盖控件匹配、页面识别、设备唤醒、日期计算、查询口令与邮件协议，使用模拟页面和 SMTP 应答，无需连接手机或登录邮箱。

```bash
bash test.sh
```

## 生成签名 APK

准备 JDK 17、Android SDK Platform 35、Build Tools 35.0.0 和 zip。密钥库应放在仓库外。使用 Bash 运行以下命令，并把两个示例路径换成本机路径。

```bash
export ANDROID_HOME=/path/to/android-sdk
export SIGNING_KEY=/path/to/your-keystore.p12
read -rs -p "Signing password: " SIGNING_PASS
export SIGNING_PASS
bash build.sh
unset SIGNING_PASS
```

构建会先运行测试，再编译、对齐并签名。安装包生成在 `build/`。也可以分别设置 `ANDROID_JAR` 和 `TOOLS` 指向平台的 android.jar 文件及 Build Tools 目录。

## 校验发行包

将同一版本的 APK 和 .sha256 文件放在同一目录，运行以下命令校验 1.13.0。

```bash
shasum -a 256 -c AutoCheckin-Compat-1.13.0.apk.sha256
"$ANDROID_HOME/build-tools/35.0.0/apksigner" verify --print-certs AutoCheckin-Compat-1.13.0.apk
```

应用 ID 为 `io.github.donghfu.checkin`。本仓库发行包的签名证书 SHA-256 指纹为 `27b1fe664e65857527a6761c507e2a96709716d41c5389d3506a55ad41de1aa7`。自行签名的 APK 无法覆盖安装使用其他签名的版本。
