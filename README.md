# 蓝味食笺

本项目是完全离线的 Android 菜谱管理应用。产品和验收规则见 [MyRecipe_App_实施方案书.md](./MyRecipe_App_实施方案书.md)。

## 环境要求

- Node.js 20 或更高版本
- JDK 17 或更高版本，用于 Android Gradle Plugin 运行
- Android SDK Platform 35、Build Tools 35.x 和 Platform Tools

Android 业务源码保持 Java 8 语法；JDK 17 仅作为构建运行时。

## 常用命令

```powershell
npm --prefix frontend install
npm run build:web
npm run build:apk
npm run install:apk
```

云端 Android Runner 也可直接执行：

```sh
npm --prefix frontend ci
npm run build:web
cd android && ./gradlew assembleDebug
```

首次构建前，将 Android SDK 路径写入 `android/local.properties`：

```properties
sdk.dir=C\:\\Android\\Sdk
```
