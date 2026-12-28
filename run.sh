#!/bin/sh
cd "$(dirname "$0")" || exit 1
mkdir -p out
[ "$1" = "share" ] && export SHARE=1
javac --release 17 -encoding UTF-8 -d out src/main/java/com/example/app/*.java && java -cp "out:lib/sqlite-jdbc-3.41.2.2.jar" com.example.app.Main
