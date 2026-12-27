#!/bin/bash
set -euo pipefail
cd "$(dirname "$0")"
if [ -z "${JAVA_HOME:-}" ] && [ -d "$HOME/workspace/tools/jdk" ]; then JAVA_HOME="$HOME/workspace/tools/jdk"; export JAVA_HOME; export PATH="$JAVA_HOME/bin:$PATH"; fi
mkdir -p build/test-classes
javac -encoding UTF-8 -d build/test-classes src/com/textbook/pathyaboi/Logic.java test/com/textbook/pathyaboi/LogicTest.java
java -cp build/test-classes com.textbook.pathyaboi.LogicTest assets/catalog.tsv
