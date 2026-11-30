#!/usr/bin/env bash
# 零依赖构建: 仅使用 JDK 内置工具 (javac/java), 无需 Maven/Gradle 联网。
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
cd "$ROOT"

# 选择 JDK 21 (如已设置 JAVA_HOME 则尊重)
if [[ -z "${JAVA_HOME:-}" ]]; then
  for candidate in \
    /opt/homebrew/opt/openjdk@21/libexec/openjdk.jdk/Contents/Home \
    /usr/local/opt/openjdk@21/libexec/openjdk.jdk/Contents/Home \
    /usr/lib/jvm/java-21-openjdk-amd64; do
    if [[ -x "$candidate/bin/javac" ]]; then
      export JAVA_HOME="$candidate"
      break
    fi
  done
fi
JAVAC="$JAVA_HOME/bin/javac"
JAVA="$JAVA_HOME/bin/java"
echo "使用 JAVA_HOME=$JAVA_HOME"
"$JAVAC" -version

BUILD_MAIN="$ROOT/build/main"
BUILD_LEGACY="$ROOT/build/legacy"
BUILD_DEMO="$ROOT/build/demo"
BUILD_SCANNER="$ROOT/build/scanner"
BUILD_TEST="$ROOT/build/test"
rm -rf "$ROOT/build"
mkdir -p "$BUILD_MAIN" "$BUILD_LEGACY" "$BUILD_DEMO" "$BUILD_SCANNER" "$BUILD_TEST"

echo "== 编译生产代码 (src/main) =="
find "$ROOT/src/main" -name '*.java' > "$BUILD_MAIN/sources.txt"
"$JAVAC" -d "$BUILD_MAIN" @"$BUILD_MAIN/sources.txt"

echo "== 编译 legacy 对比代码 (src/legacy, 不打包进生产构件) =="
find "$ROOT/src/legacy" -name '*.java' > "$BUILD_LEGACY/sources.txt"
"$JAVAC" -cp "$BUILD_MAIN" -d "$BUILD_LEGACY" @"$BUILD_LEGACY/sources.txt"

echo "== 编译攻防演示 (src/demo, 依赖 main+legacy) =="
find "$ROOT/src/demo" -name '*.java' > "$BUILD_DEMO/sources.txt"
"$JAVAC" -cp "$BUILD_MAIN:$BUILD_LEGACY" -d "$BUILD_DEMO" @"$BUILD_DEMO/sources.txt"

echo "== 编译扫描器 (src/scanner) =="
find "$ROOT/src/scanner" -name '*.java' > "$BUILD_SCANNER/sources.txt"
"$JAVAC" -d "$BUILD_SCANNER" @"$BUILD_SCANNER/sources.txt"

echo "== 编译测试 (tests/java) =="
find "$ROOT/tests/java" -name '*.java' > "$BUILD_TEST/sources.txt"
"$JAVAC" -cp "$BUILD_MAIN:$BUILD_LEGACY:$BUILD_SCANNER" \
  -d "$BUILD_TEST" @"$BUILD_TEST/sources.txt"

case "${1:-test}" in
  test)
    echo "== 运行测试 =="
    "$JAVA" -cp "$BUILD_MAIN:$BUILD_LEGACY:$BUILD_SCANNER:$BUILD_TEST" test.AllTests
    ;;
  demo)
    echo "== 运行攻防对比演示 =="
    "$JAVA" -cp "$BUILD_MAIN:$BUILD_LEGACY:$BUILD_DEMO" com.seed.export.DemoMain
    ;;
  scan)
    shift
    echo "== 扫描器 CLI =="
    "$JAVA" -cp "$BUILD_SCANNER" com.seed.scanner.ScannerMain "$@"
    ;;
  all)
    echo "== 运行测试 =="
    "$JAVA" -cp "$BUILD_MAIN:$BUILD_LEGACY:$BUILD_SCANNER:$BUILD_TEST" test.AllTests
    echo "== 运行攻防对比演示 =="
    "$JAVA" -cp "$BUILD_MAIN:$BUILD_LEGACY:$BUILD_DEMO" com.seed.export.DemoMain
    ;;
  *)
    echo "未知目标: $1 (支持: test|demo|scan|all)" >&2
    exit 2
    ;;
esac
