# M2SGuard

Minecraft2Shell 字体漏洞的客户端侧防护模组，支持 Fabric 1.20.5 ~ 1.21.11。

## 漏洞背景

Minecraft2Shell 利用服务器资源包里的特制 TrueType 字体：字体 `fpgm` / `prep` / `glyf` 字节码中的提示（hinting）指令会在 FreeType 渲染字形时被解释执行，触发原生内存越界写入，最终可导致远程代码执行。

- 受影响：1.20.5 ~ 1.21.11（FreeType 2.13.2 路径）
- 已修复：26.1 起（FreeType 2.15.0）；1.20.5 ~ 1.21.11 截至公告仍无官方修复
- 参考：https://wurst.wiki/minecraft2shell

## 防护原理

在 FreeType 接触字体数据之前把可执行字节码全部去掉：

1. Mixin 注入 `com.mojang.blaze3d.platform.TextureUtil#readResource(InputStream)`，这是 TTF 进入 `FT_New_Memory_Face` 前的唯一读取入口；
2. 识别 sfnt / TTC 字体结构；
3. 将 `fpgm`、`prep` 表标签改写为无效标签，使 FreeType 直接忽略这两张表；
4. 遍历 `loca` / `glyf`，把每个简单字形和复合字形的指令字节清零，保留 `instructionLength` 与字体结构；
5. 字形轮廓、字形映射、度量等数据保持不变，视觉上仅失去 hinting，不会花屏或掉字。

由于字节码在进入解释器之前就已被删除，无论字体来自陌生服务器资源包、手动安装的材质包，还是其他模组，攻击路径都不成立。

## 支持环境

- Minecraft Java Edition 1.20.5 ~ 1.21.11
- Fabric Loader >= 0.15.0
- Java 21
- 客户端模组（专用服务器无效，也不需要）
- 不依赖 Fabric API

## 分支

- `main`：通用源码，默认构建 1.20.5 ~ 1.21.11 通用包；
- `1.20.5`、`1.20.6`、`1.21`、`1.21.1` … `1.21.11`：每个分支固定一个 Minecraft / Yarn 版本，`gradle.properties` 已配置好，直接构建即可得到对应版本包；
- `dist/` 内提供通用包，以及 1.20.5、1.21.11 两个已构建的单版本包。

## 安装

1. 安装对应版本的 Fabric Loader；
2. 把 `m2sguard-1.0.0+1.20.5-1.21.11.jar` 放进 `.minecraft/mods`；
3. 启动游戏。日志出现 `[M2SGuard] 字体防护已启用` 即生效。

## 配置

首次启动生成 `config/m2sguard.properties`：

```properties
enabled=true
log-stripped=true
```

- `enabled`：总开关，关闭后完全不介入字体加载；
- `log-stripped`：剥离字节码时是否输出日志。

## 构建

项目使用 Fabric Loom，Java 21。

```powershell
# 通用包（1.20.5 ~ 1.21.11 一个 jar）
.\build-all.ps1

# 按版本分别出包
.\build-all.ps1 -All

# 指定版本
.\build-all.ps1 -Versions 1.20.5,1.21.11
```

产物在 `build/libs`。

## 说明与边界

- 本项目只清除 TrueType 提示字节码，这是 Minecraft2Shell 的攻击面；不修改 FreeType 原生库。
- 不会拦截资源包下载，也不替代“不要接受陌生服务器资源包”的基本习惯。
- 对 CFF/OTF 轮廓字体不做改写（其不使用 TrueType 字节码解释器）。
- 若字体文件本身损坏，模组会安全跳过，不会导致游戏崩溃。
## 多版本说明

- 一个通用 jar 即可覆盖 1.20.5 ~ 1.21.11，`fabric.mod.json` 中声明 `minecraft: ">=1.20.5 <1.21.12"`。
- 已在 1.20.5 与 1.21.11 两个端点上分别用对应 Yarn 映射编译通过。
- 1.20.5 的 `TextureUtil.readResource` 返回未 flip 的缓冲区，1.21.11 内部已 flip；防护逻辑同时兼容两种状态。
- 需要按版本单独出包时运行 `build-all.ps1 -All` 或 `-Versions 1.20.5,1.21.11`。

## 校验记录

使用 Windows 自带 Arial 字体（4503 个字形）做结构校验：

- 清洗前：`fpgm`、`prep` 存在，多个字形带指令；
- 清洗后：`fpgm`、`prep` 标签被移除，3714 个字形指令字节全部清零；
- fontTools 重新解析无警告，字形轮廓与字符映射完整。
- 另用 msgothic.ttc（3 个 face、22132 个字形程序）验证 TTC 集合路径，解析仍无警告。