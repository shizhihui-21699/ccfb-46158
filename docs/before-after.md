# 审批校验: 修复前后对比

## 修复前 (src/legacy, 已废弃, 不打包进生产构件)

```java
public static boolean isApproved(ExportRequest request) {
    // getBoolean = Boolean.parseBoolean(System.getProperty(入参))
    return Boolean.getBoolean(request.legacyApprovalFlag());
}
```

请求方可完全控制入参, 而该入参被当作系统属性名使用。填入任意值为
`"true"` 的系统属性名即返回真, 审批被绕过。

## 修复后 (src/main/java/com/seed/export/security/ApprovalVerifier.java)

```java
public ApprovalRecord verify(ExportRequest request) {
    // 1. 必须带服务端审批单号
    // 2. 审批单必须存在于服务端仓储
    // 3. 状态必须是 APPROVED
    // 4. 审批单数据集必须与请求一致
    // 5. 审批单必须在有效期内
    // 6. 遗留标记只做一致性校验, 不参与授权:
    //    Flags.parseBoolean 严格按文本解析, 不查任何系统属性
}
```

## 关键差异

| 维度 | 修复前 | 修复后 |
| --- | --- | --- |
| 授权依据 | 请求方自带的标记字符串 | 服务端审批系统中的审批单 |
| 标记解析 | `Boolean.getBoolean` (查系统属性) | `Flags.parseBoolean` (纯文本) |
| 攻击者能否自证已审批 | 能, 注入属性名即可 | 不能, 审批单无法伪造 |
| 数据集越权 | 不控制 | 审批单与数据集绑定校验 |
| 时效 | 不控制 | 过期/撤销审批单一律拒绝 |
| 遗留接口兼容 | — | 标记可空; 存在且矛盾才拒绝 |

## 数值类 API 的同源问题

`Integer.getInteger` / `Long.getLong` 语义相同且更危险: 属性不存在时
返回 `null`, 若调用处直接拆箱给基本类型会抛 NPE (可被用于拒绝服务)。
扫描器对三个 API 同等覆盖; 数值解析应使用 `Integer.parseInt` /
`Long.parseLong` (本仓 `Flags.parseInt` 封装了默认值回退)。
