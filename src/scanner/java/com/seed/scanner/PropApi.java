package com.seed.scanner;

import java.util.List;
import java.util.Optional;

/**
 * 扫描目标 API 目录: 名字像"解析", 实际按名字查系统属性的方法。
 *
 * <ul>
 *   <li>{@code Boolean.getBoolean(String)} —— 等价于
 *       {@code Boolean.parseBoolean(System.getProperty(name))}</li>
 *   <li>{@code Integer.getInteger(String)} / 两参/三参重载 —— 属性缺失返回 null</li>
 *   <li>{@code Long.getLong(String)} / 两参/三参重载 —— 同上, 拆箱有 NPE 风险</li>
 * </ul>
 */
final class PropApi {

    /** 目标方法的全限定名 -> 简短展示名。 */
    record Target(String owner, String name, String display) {
    }

    static final List<Target> TARGETS = List.of(
            new Target("java.lang.Boolean", "getBoolean",
                    "java.lang.Boolean.getBoolean"),
            new Target("java.lang.Integer", "getInteger",
                    "java.lang.Integer.getInteger"),
            new Target("java.lang.Long", "getLong",
                    "java.lang.Long.getLong"));

    private PropApi() {
    }

    /**
     * 符号解析优先: 通过 javac 的 Element 元数据精确匹配目标方法。
     * 无法解析 (缺依赖导致符号缺失) 时返回 empty, 调用方退化为名字匹配。
     */
    static Optional<Target> matchBySymbol(String ownerQualified, String methodName) {
        for (Target t : TARGETS) {
            if (t.owner().equals(ownerQualified) && t.name().equals(methodName)) {
                return Optional.of(t);
            }
        }
        return Optional.empty();
    }

    /**
     * 退化匹配: 仅按方法名匹配, 且要求接收者写法显式指向 java.lang 包装类
     * (如 Boolean.getBoolean(...)), 避免把用户自定义的同名方法误判为目标 API。
     */
    static Optional<Target> matchByName(String receiverSource, String methodName) {
        for (Target t : TARGETS) {
            if (!t.name().equals(methodName)) {
                continue;
            }
            String simpleOwner = t.owner().substring(t.owner().lastIndexOf('.') + 1);
            String normalized = receiverSource.replaceAll("\\s+", "");
            if (normalized.equals(simpleOwner)
                    || normalized.equals(t.owner())
                    || normalized.endsWith("." + simpleOwner)) {
                return Optional.of(t);
            }
        }
        return Optional.empty();
    }
}
