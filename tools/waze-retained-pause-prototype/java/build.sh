#!/usr/bin/env bash
set -euo pipefail
pause_java_dir=$(cd -- "$(dirname -- "${BASH_SOURCE[0]}")" && pwd)
pause_project_dir=$(cd -- "$pause_java_dir/../../../../.." && pwd)
pause_jdk=/home/ccarre/.local/share/rea/native/jdk-21.0.12.1+1/bin
pause_sdk=/home/ccarre/android-sdk
pause_libs='/home/ccarre/.local/share/rea/native/ghidra_12.1.4_PUBLIC/Ghidra/Features/FileFormats/lib/*:/home/ccarre/.local/share/rea/native/ghidra_12.1.4_PUBLIC/Ghidra/Framework/Generic/lib/*'
mkdir -p "$pause_java_dir/classes" "$pause_java_dir/rewriter-classes" "$pause_java_dir/test-classes" "$pause_java_dir/helper-dex"
"$pause_jdk/javac" -proc:none --release 8 -cp "$pause_sdk/platforms/android-35/android.jar" -d "$pause_java_dir/classes" "$pause_java_dir"/src/com/byd/waze/pause/*.java
"$pause_jdk/javac" -proc:none -cp "$pause_java_dir/classes" -d "$pause_java_dir/test-classes" "$pause_java_dir/test/PauseControllerTest.java"
"$pause_jdk/java" -cp "$pause_java_dir/classes:$pause_java_dir/test-classes" PauseControllerTest
"$pause_jdk/javac" -proc:none -cp "$pause_libs" -d "$pause_java_dir/rewriter-classes" "$pause_java_dir/RewriteRetainedPause.java" "$pause_java_dir/PinMethods.java"
"$pause_sdk/build-tools/36.0.0/d8" --release --min-api 29 --lib "$pause_sdk/platforms/android-35/android.jar" --output "$pause_java_dir/helper-dex" $(find "$pause_java_dir/classes" -name '*.class' -print)
if (( $# )); then
    "$pause_jdk/java" -Xmx3g -cp "$pause_java_dir/rewriter-classes:$pause_libs" RewriteRetainedPause "$@"
fi
