# 品种基因数据导出服务 —— 审批校验修复与系统属性误用扫描器

## 1. 漏洞背景

导出服务在导出前需要校验请求是否携带"审批通过"标记。原实现把请求头中的
标记字符串直接传给了一个名字看起来像"文本 → 布尔解析"的标准库方法:

```java
// src/legacy/java/com/seed/export/legacy/VulnerableApprovalCheck.java (已废弃)
public static boolean isApproved(ExportRequest request) {
    return Boolean.getBoolean(request.legacyApprovalFlag());
}
```

`Boolean.getBoolean(String)` **并不解析入参文本**。它的真实语义等价于:

```java
Boolean.parseBoolean(System.getProperty(name))
```

即把入参当作 **运行时系统属性名** 去查表。同类"名字像解析、实际查属性"的
方法还有:

| 方法 | 实际行为 | 附加风险 |
| --- | --- | --- |
| `Boolean.getBoolean(String)` | 查系统属性再 parseBoolean | 标记可被属性名注入绕过 |
| `Integer.getInteger(String[, ...])` | 查系统属性再 valueOf | 属性缺失返回 `null`, 拆箱 NPE |
| `Long.getLong(String[, ...])` | 同上 | 同上 |

### 攻击路径

1. 应用以 `-Dseed.export.audit.enabled=true` (或任意值为 `"true"` 的属性) 启动;
2. 攻击者在请求的审批标记头中填入该系统属性名, 而不是 `"true"`;
3. `Boolean.getBoolean("seed.export.audit.enabled")` 返回 `true`;
4. 审批闸门被绕过, 未审批的基因数据整包导出。

## 2. 修复方案 (src/main)

授权模型从"信任请求自带标记"改为"只信任服务端审批单":

1. **唯一授权凭证是服务端审批单号** (`ApprovalVerifier`):
   单号必须存在、状态为 `APPROVED`、数据集匹配、未过期;
2. 请求中的遗留审批标记**不再参与授权判定**, 仅在显式携带时与服务端
   结论做一致性比对 (矛盾即拒绝, 作为审计信号); 缺失则放行, 保持向后兼容;
3. 文本一律用 `Flags.parseBoolean` / `Flags.parseInt` 严格解析
   (`"true"` 忽略大小写为真, 其余皆假), 绝不触碰系统属性;
4. 合法的系统属性读取保留在 `FeatureFlags` 中, 键名为编译期常量。

**合法审批流程不受影响**: 申请 → 审批通过 → 持审批单号导出, 行为与修复前一致;
不带遗留标记的请求同样可用。

## 3. 扫描器 (src/scanner)

命令行静态检查工具, 基于 JDK 内置 javac Tree API, **零第三方依赖、不执行
被测代码、不生成字节码**。检测上述三个方法中**键名受请求输入控制**的误用。

### 误报压制 (核心难点)

工具区分"真的想读系统属性"和"把属性查询当文本解析":

| 键名形态 | 分级 | 处理 |
| --- | --- | --- |
| 字符串字面量 `getBoolean("seed.audit")` | SAFE | 不报 |
| 编译期常量 / 常量拼接 / 字面量局部变量 | SAFE | 不报 |
| 方法参数、参数流转的局部变量、调用返回值 (如 `request.getHeader(...)`)、含不可信部分的拼接 | HIGH | 阻断级, 退出码 1 |
| 实例字段、三元表达式等过程内无法确定来源 | MEDIUM | 人工复核, 默认不阻断 |

匹配采用两级策略: 优先用 javac 符号精确匹配 (静态导入/全限定名通吃);
当外部依赖缺失导致 `analyze` 失败时, 自动降级为"方法名 + 接收者形态"
名字匹配, 且不会把用户自定义的同名方法误判为目标 API。

### 用法

```bash
./build.sh test                      # 编译 + 全部 30 个测试
./build.sh demo                      # 攻防对比演示
./build.sh scan <目录> [扫描器选项]   # 封装入口

# 直接调用
java -cp build/scanner com.seed.scanner.ScannerMain [选项] <扫描根目录>
```

| 选项 | 说明 |
| --- | --- |
| `--json` | JSON 输出, 便于 CI 解析 |
| `--min-severity HIGH\|MEDIUM` | 输出阈值, 默认 HIGH |
| `--fail-on MEDIUM` | MEDIUM 也使退出码非零 |
| `--classpath PATH` | 被测代码类路径, 减少符号降级 |
| `--verbose` | 打印 javac 诊断 |

退出码: `0` 干净 · `1` 存在阻断级发现 · `2` 用法/IO 错误。

### 本仓扫描结果

```
src/main   → 0 发现 (FeatureFlags 的常量键名合法读取不被误报)
src/legacy → 1 HIGH (漏洞复现类, 按设计不打包进生产构件)
```

## 4. 工程布局

```
src/main      生产代码 (审批模型、修复后的校验器、导出服务、特性开关)
src/legacy    漏洞复现类, 独立源集, 不进生产 jar
src/demo      攻防对比演示入口
src/scanner   命令行扫描器
tests/java    30 个测试 (审批行为、漏洞回归、扫描器检出/防误报/降级)
tests/fixtures 扫描器测试夹具 (含 SAFE/HIGH/MEDIUM 全形态与降级夹具)
build.sh      零依赖构建 (仅需 JDK 21+, 无需 Maven/Gradle 联网)
docs/         漏洞前后对比
```

## 5. 构建要求

JDK 21+ (使用内置 `javax.tools` / `com.sun.source.util` API)。
脚本会自动发现 Homebrew 安装的 `openjdk@21`, 也可通过 `JAVA_HOME` 指定。
