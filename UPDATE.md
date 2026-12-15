# 更新指南（下次发版照着做）

## 0. 先说清楚三件事

- **包名已固定**：`io.github.sempercrescit.dyclean`。再改包名就等于换一个 App，已安装用户要重装。
- **签名密钥**：必须用 `dyclean-keys/dyclean-release.keystore`（SHA-256 `EE:D3:5B:17:…:2C`），
  换了密钥已安装用户无法覆盖升级。
- **作用域**：`com.ss.android.ugc.aweme`，写在 `AndroidManifest.xml` 的 `xposedscope` 里。

## 1. 改版本号

- `AndroidManifest.xml`：`android:versionCode` 加 1，`android:versionName` 改成新版本
- `src/io/github/sempercrescit/dyclean/Cfg.java`：`VERSION` 同步

## 2. 编译

```sh
mkdir -p tool
cp <你的备份>/dyclean-release.keystore tool/dyclean.keystore   # 复用同一签名
JAVA_HOME=/path/to/jdk17 \
ANDROID_JAR=/path/to/android.jar \
R8_JAR=/path/to/r8.jar \
APKSIG_JAR=/path/to/apksig.jar \
API_JAR=/path/to/api-82.jar \
AAPT=/usr/bin/aapt \
sh build.sh
# 产物 out/DouyinSearchCleaner.apk，脚本会自动做 v1/v2/v3 签名并自检
```

核对签名指纹：

```sh
keytool -list -v -keystore tool/dyclean.keystore -storepass dyclean | grep SHA256
# 应该是 EE:D3:5B:17:14:5A:D7:9A:D9:3C:66:ED:68:34:8F:C7:…:2C
```

## 3. 发到 GitHub 源仓库

```sh
git add -A && git commit -m "release: v2.9"
git tag v2.9 && git push origin main --tags
# 然后在 GitHub 上建 release，附 out/DouyinSearchCleaner.apk
```

## 4. 同步到 LSPosed 模块仓库

仓库：`Xposed-Modules-Repo/io.github.sempercrescit.dyclean`（只有 SUMMARY / README.md / Releases，**不要放源码**）

- **Release tag**：`版本号-版本名`，例如 `14-2.9`
- **Release 标题**：版本名，例如 `2.9`
- **正文**：更新日志
- **附件**：APK（必须带，机器人靠它识别更新）

`SUMMARY` / `README.md` 有内容变化时再改；改完站点会在约 3 个工作日内重新构建。

## 5. 出问题怎么排查

`src/…/Cfg.java` 里四个开关：

| 常量 | 作用 |
| --- | --- |
| `TOAST` | 开启后每个关键节点弹吐司（已注入 / 已隐藏 / 没定位到） |
| `DUMP_ON_SUCCESS` | 成功隐藏后也导出一份结构 |
| `DATA_SPY` | 抓 Lynx 数据（判断能否数据层移除） |
| `MAX_DUMPS` | 每个界面最多导出几份 |

导出位置：`/sdcard/Download/DSH-Go/dyclean/`
- `status.txt`：每次进程注入记录
- `dump-*.txt`：定位失败时的视图树
- `hidden-ok-*.txt`：成功后的真实嵌套树 + 祖先链
- `payload-*.txt`：抓到的 Lynx 数据

## 6. 改定位规则时的入口

| 文件 | 职责 |
| --- | --- |
| `SearchCleaner` | 生命周期、逐帧拦截窗口、原生路径（热榜文字锚点） |
| `LynxHider` | Lynx 模板的结构 + 几何定位、隐藏、位移补位 |
| `ViewScan` | 视图树工具（BFS、文字、id、Lynx 判断） |
| `Cfg` | 版本、关键词、阈值 |

`LynxHider.findGrid()` 的判据是：整屏宽、6~14 个子节点、格子等高、正好 2 列 × ≥3 行、
每格约半宽、位于页面顶部 42% 以内、不在 ViewPager 里。抖音换模板时优先调这里。
