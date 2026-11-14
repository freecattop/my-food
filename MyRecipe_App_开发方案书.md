# 个人菜谱管理 Android App 完整技术与研发方案书（AI 编程投喂版）

> **文档用途**：本方案书为《私人菜谱本（MyRecipe）》Android 客户端的完整产品需求与技术规范文档，可直接作为系统上下文投喂给 AI 编程助手（如 Cursor、Windsurf、Claude、ChatGPT）分阶段生成工程代码。

---

## 一、 项目概述与核心架构选型

### 1.1 项目背景与运行模式
* **产品名称**：私人菜谱本（MyRecipe）
* **部署模式**：**100% 纯本地离线运行**，无任何外部后端服务器或云端依赖。所有用户账号、分类、菜谱文本、图片文件均保存在用户手机本地存储空间。
* **开发与打包工作流**：全程在 **VS Code** 中编写前后端代码，并通过根目录 `npm` 脚本调用命令行完成前端编译与 Android APK 打包，无需依赖 Android Studio 图形界面。

### 1.2 混合技术架构（Hybrid Architecture）
为同时满足使用 Vue 构建现代化移动端 UI、原生逻辑指定使用 Java（JDK 1.8）以及零服务器本地持久化的要求，采用 **Android Java 原生壳 + 本地托管 Vue 3 SPA** 架构：

1. **前端表现层（Vue 3 + Vant 4）**：构建单页应用，打包后的静态文件输出至 `android/app/src/main/assets/web/`，由原生 `WebView` 加载。
2. **原生业务与存储层（Android Java 8）**：负责 SQLite (Room) 数据库读写、系统相册选图与本地私有目录压缩存储、ZIP 数据包导入导出、屏幕常亮锁控制、原生响铃与震动提醒。
3. **前后端通信桥梁（JSBridge）**：通过 `WebView.addJavascriptInterface(bridge, "AndroidBridge")` 暴露原生方法；前端封装统一 Promise 异步调用机制（通过 `callbackId` 配合 `webView.evaluateJavascript` 回调结果）。**禁止前端使用 `localStorage` 存储核心业务数据。**

---

## 二、 严格版本锁定与工程目录规范（AI 必须遵守）

### 2.1 编译环境与依赖版本锁死（防报错铁律）
* **JDK 版本**：严格使用 **JDK 1.8**。所有 Java 代码严禁使用 Java 9+ 语法（禁止 `var`、`List.of()`、Text Blocks、Stream Java 9+ 新 API 等）。
* **Gradle 与 AGP 版本**：
  * Gradle Wrapper：`6.7.1`
  * Android Gradle Plugin (AGP)：`4.2.2`（原生完美兼容 JDK 1.8 的最新稳定版）
  * `compileSdkVersion` / `targetSdkVersion`：`30`
  * `minSdkVersion`：`24`
* **Android 核心依赖版本**：
  * `androidx.appcompat:appcompat:1.3.1`
  * `androidx.room:room-runtime:2.3.0` + `annotationProcessor "androidx.room:room-compiler:2.3.0"`
  * `androidx.webkit:webkit:1.4.0`（使用 `WebViewAssetLoader` 映射本地 `assets/web/` 和内部存储 `files/images/` 为 `https://appassets.androidplatform.net/` 虚拟域名）
  * `com.google.code.gson:gson:2.8.9`
* **前端核心依赖版本**：
  * `vue`: `^3.3.4`
  * `vue-router`: `^4.2.4`（必须使用 `createWebHashHistory` Hash 模式）
  * `vant`: `^4.6.0`
  * `vite`: `^4.4.9`（配置 `base: './'`，`build.outDir: '../android/app/src/main/assets/web'`）

### 2.2 Monorepo 统一目录结构
- `package.json`：根目录聚合脚本（`dev:web`, `build:web`, `build:apk`, `build:apk:win`, `install:apk`）
- `frontend/`：Vue 3 前端项目（`Login.vue`, `Home.vue`, `CategoryManage.vue`, `RecipeEdit.vue`, `RecipeDetail.vue`, `Profile.vue`, `utils/bridge.js`）
- `android/`：Android Java 8 原生项目（`MainActivity.java`, `bridge/AndroidBridge.java`, `db/` 实体与 DAO, `utils/SecurityUtils.java`, `utils/ImageUtils.java`, `utils/BackupManager.java`）

---

## 三、 本地数据库设计（Room / SQLite）

所有业务表绑定 `user_id` 实现多账号本地数据隔离。图片仅存相对文件名，物理文件存放在 `Context.getFilesDir()/images/` 目录下，通过 `https://appassets.androidplatform.net/images/<文件名>` 访问。

1. **`users`（用户表）**：`id` (PK), `username` (UNIQUE), `password_hash` (SHA-256), `nickname`, `created_at`
2. **`categories`（分类表）**：`id` (PK), `user_id` (FK), `name`, `sort_order`
3. **`recipes`（菜谱主表）**：`id` (PK), `user_id` (FK), `category_id` (默认 0 未分类), `title`, `cover_image` (**必填**), `cook_time` (分钟), `difficulty` (1-5), `notes`, `updated_at`
4. **`ingredients`（食材明细表）**：`id` (PK), `recipe_id` (FK 级联删除), `name`, `amount`, `sort_order`
5. **`steps`（做菜步骤表）**：`id` (PK), `recipe_id` (FK 级联删除), `step_number`, `description`, `step_image` (**非强制可选**), `timer_seconds` (默认 0)

---

## 四、 核心功能模块需求（PRD）

1. **用户登录与多账号管理**：账号密码注册（自动初始化 4 个默认分类：`家常小炒`、`汤羹煲仔`、`烘焙甜点`、`减脂轻食`）、登录态存 `SharedPreferences` 免密登录、修改昵称与密码、退出登录。
2. **菜谱分类与多维搜索**：分类增删改（删除分类将菜谱归入未分类 `0`）；首页分类 Tab 筛选 + 菜名/食材名联合模糊搜索。
3. **菜谱录入与编辑**：成品封面图**强制校验**（压缩至 max 1080px, JPEG 80%）；动态食材列表；动态做菜步骤（支持排序、**步骤配图非强制可选**、可选预设倒计时）；编辑时事务覆盖并清理废弃图片。
4. **详情查看与防息屏烹饪模式**：备菜清单勾选划线；进入详情页自动调用 `setKeepScreenOn(true)` 保持屏幕常亮，离开路由或销毁时强制恢复息屏；步骤内嵌计时 + 全局悬浮快捷倒计时，归零调用 `triggerTimerAlert()` 响铃震动提醒。
5. **本地数据 ZIP 打包导入与导出**：通过 SAF 系统文件选择器导出含 `data.json` 与 `images/` 的 `.zip` 备份包；导入时解压校验并在 Room 事务中重映射分类、重命名图片、重新生成主键绑定当前 `user_id`。

---

## 五、 分步 AI 编程执行提示词（防截断 5 阶段指令）

### 阶段 1 提示词：工程骨架 + JDK 1.8 构建配置 + 用户登录注册闭环
请严格按照上述方案规范执行【第 1 阶段】开发任务。严格遵守 JDK 1.8 语法、AGP 4.2.2、Gradle 6.7.1、compileSdkVersion 30 锁定配置，严禁使用 // TODO 占位符。输出完整代码：1) 根目录 package.json；2) Android 构建文件（build.gradle、settings.gradle、gradle-wrapper.properties、AndroidManifest.xml）；3) Room 数据库完整实体与 DAO（User、Category、Recipe、Ingredient、Step、AppDatabase、UserDao、CategoryDao、RecipeDao 含注册自动建 4 个默认分类事务）及 SecurityUtils.java；4) MainActivity.java（WebViewAssetLoader 映射）与 AndroidBridge.java（异步回调底座及 register、login、getCurrentUser、updateProfile、logout 接口）；5) Vue 3 基础工程及 Login.vue（含自动登录检查与跳转占位的 Home.vue）。

### 阶段 2 提示词：原生相册选图压缩 + 分类管理 + 首页列表与多维搜索
第 1 阶段已完成。请继续执行【第 2 阶段】开发任务，输出完整可编译代码：1) Android 端编写 ImageUtils.java（Uri 读取、1080px 等比压缩保存至 files/images/、删除旧图），完善 MainActivity 与 AndroidBridge 实现 pickImage、分类增删改查接口（getCategories、addCategory、renameCategory、deleteCategory）及 getRecipeList（支持按分类筛选与菜名/食材名联合模糊搜索）；2) Vue 3 端完整实现 Home.vue（搜索栏、分类 Tab、封面卡片列表、新建悬浮按钮、底部导航）、CategoryManage.vue（分类管理）及 Profile.vue（个人中心与改密弹窗）。

### 阶段 3 提示词：菜谱新增与编辑（封面强制校验 + 动态食材/步骤 + 可选配图）
请继续执行【第 3 阶段】开发任务，完整实现菜谱新增与编辑功能：1) Android 端在 RecipeDao 与 AndroidBridge 中实现 saveRecipe（@Transaction 事务保存/更新主表与子表，清理废弃图片）、getRecipeDetail（含排序子表与完整图片虚拟域名 URL）、deleteRecipe（级联删除及清理磁盘图片）；2) Vue 3 端完整实现 RecipeEdit.vue（支持新建与编辑回显：封面图必填校验拦截、菜名/分类/耗时/难度/心得、动态食材列表、动态步骤列表含排序、非强制可选配图上传/删除及预设倒计时分钟数）。

### 阶段 4 提示词：菜谱详情 + 备菜勾选 + 屏幕常亮控制 + 原生响铃震动倒计时
请继续执行【第 4 阶段】开发任务，完整实现菜谱详情与烹饪辅助模式：1) Android 端在 AndroidBridge 中实现 setKeepScreenOn(boolean enable)（UI 主线程控制 FLAG_KEEP_SCREEN_ON）与 triggerTimerAlert()（播放默认通知音并触发震动）；2) Vue 3 端完整实现 RecipeDetail.vue（进入自动开启屏幕常亮、顶部手动开关、onBeforeRouteLeave 与 onUnmounted 强制关闭常亮；交互式备菜勾选划线；步骤列表与配图预览；步骤内嵌计时按钮 + 底部悬浮快捷倒计时器，归零触发响铃震动并弹窗提醒）。

### 阶段 5 提示词：本地数据 ZIP 打包导出与导入迁移（完整收尾）
请继续执行【第 5 阶段】收尾开发任务，完整实现本地数据与图片的 ZIP 打包导出与导入功能：1) Android 端新建 BackupManager.java 并接入 MainActivity 与 AndroidBridge，实现 exportBackup（ACTION_CREATE_DOCUMENT 打包 data.json 与 images/ 为 ZIP）与 importBackup（ACTION_OPEN_DOCUMENT 解压校验并在 Room 事务中合并同名分类、重命名拷贝图片、重生成主键入库并清理临时目录）；2) Vue 3 端完善 Profile.vue 绑定导入导出按钮及 Loading 反馈，检查全项目 router/index.js 确保全链路闭环无死链。
