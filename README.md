# 抖音搜索净化 · DouyinSearchCleaner

一个 LSPosed 模块：**隐藏抖音搜索页的「猜你想搜」推荐词块**，保留搜索框、搜索历史和下面的热榜。

只在你自己的抖音进程里改视图，不修改抖音安装包、不改系统、不联网。

![效果图](docs/screenshot.jpg)

> 上图：搜索页里「猜你想搜」那一块已经消失，热榜正常保留。

## 特性

- **两个入口都生效**：直接点搜索框、以及「搜过词之后再次回到搜索页」两种页面模板都覆盖
- **不闪现**：在绘制前拦截（`OnPreDrawListener`），词块一帧都不会出现在屏幕上
- **不留空白**：隐藏词块后把下方内容整体上移补位
- **不依赖资源 id**：抖音每次发版都会混淆 id，这里靠结构 + 几何定位
- **不误伤**：只在搜索中间页生效，排除结果页的视频瀑布流；含输入框、含 Lynx 渲染的候选块一律跳过

## 安装

1. 下载 `DouyinSearchCleaner.apk` 安装（装完桌面没有图标是正常的，它是纯模块）
2. 打开 **LSPosed 管理器 → 模块**，勾选「抖音搜索净化」
3. 点进模块 → **作用域**，勾选「抖音」
4. 强制停止抖音（或重启手机），重新打开

需要：Android 5.0+、已安装 LSPosed / EdXposed。

## 原理

抖音搜索中间页是 **Lynx 动态页**（`AnnieXLynxView`），文字不是 `TextView`，所以按关键字找控件是行不通的；
但每个 Lynx 元素仍然是真实的 Android View，由 Lynx 按绝对坐标摆放，长这样：

```
AndroidView [0,176,1440,694]            ← 词块外层（标题 + 网格），隐藏这一层
  AndroidView [28,28,1412,518] ch=8       ← 2 列 × 4 行，每格 692×123
```

模块在 `Activity.onResume` 后挂两个观察者：

1. `OnGlobalLayoutListener`：兜底，布局变化后周期性检查
2. `OnPreDrawListener`：绘制前拦截，命中就让这一帧不画

定位规则（`LynxHider`）：在搜索中间页容器里找一个
**整屏宽、子节点 6~14 个、格子高度一致、正好 2 列 × ≥3 行、每格约半宽**的容器，即「猜你想搜」网格；
命中后隐藏其外层，并把后面的兄弟节点上移 -h 补齐空白（位移是幂等的，Lynx 重渲染后会补设）。

另外保留一条「原生路径」：老版本 / 非 Lynx 入口里用「抖音热榜」这行文字定位热榜 Tab，取它正上方含 4 条以上文字的兄弟节点。

## 已知问题

- 抖音改版后页面结构可能变化，出现漏网时可提 issue，附上 `LSPosed → 日志` 里 `DYClean` 开头的行
- 部分模板下热榜/列表会先被上移，滚动位置可能有轻微跳动

## 从源码构建

不需要 Android Studio，`build.sh` 只要 JDK 17 + 几个 jar：

| 变量 | 内容 |
| --- | --- |
| `JAVA_HOME` | JDK 17（含 javac / keytool） |
| `ANDROID_JAR` | SDK 里 `platforms/android-34/android.jar` |
| `R8_JAR` | `r8.jar`（内含 d8） |
| `APKSIG_JAR` | `com.android.tools.build:apksig` |
| `API_JAR` | `de.robv.android.xposed:api:82` |
| `AAPT` | `aapt` 可执行文件 |

```sh
JAVA_HOME=/path/to/jdk \
ANDROID_JAR=/path/to/android.jar \
R8_JAR=/path/to/r8.jar \
APKSIG_JAR=/path/to/apksig.jar \
API_JAR=/path/to/api-82.jar \
AAPT=/usr/bin/aapt \
sh build.sh
# 产物：out/DouyinSearchCleaner.apk（自动生成签名 keystore 并做 v1/v2/v3 签名自检）
```

目录：

```
AndroidManifest.xml      LSPosed 模块声明（xposedmodule / xposedscope）
assets/xposed_init       入口类
src/io/github/sempercrescit/dyclean/
  HookEntry             LSPosed 入口，hook Activity.onResume
  SearchCleaner         生命周期、逐帧拦截、原生路径定位
  LynxHider             Lynx 模板下的结构定位与隐藏
  ViewScan              视图树工具（BFS / 文字 / id）
  Diag / Probe          诊断（可在 Cfg 里开吐司和视图树导出）
  Cfg                   版本、关键词、阈值等常量
tools/Sign.java         apksig 签名 + 校验
build.sh                无 Gradle 构建脚本
```

## 免责声明

仅供个人学习与自用，请勿用于商业分发。使用第三方客户端修改工具可能违反抖音的用户协议，风险自负。

## License

[MIT](LICENSE)
