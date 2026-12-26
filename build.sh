#!/bin/bash
# Compiles every plugin into jars/: build.sh <JDK home> <folder with Paper's libraries/> <folder with the plugin jars>
set -e; cd "$(dirname "$0")"; jdk=$1; mkdir -p jars; rm -rf out; status=0
deps=$(find "$2" "$3" -name '*.jar' | tr '\n' ':')
for m in core teleport regions stash cases buyer clans events; do
  [ -d $m/src ] || continue; mkdir -p out/$m
  name=$(sed -n 's/^name: //p' $m/res/plugin.yml)
  "$jdk/bin/javac" --release 21 -proc:none -Xlint:all,-processing,-serial,-classfile,-deprecation,-path -encoding UTF-8 -d out/$m -cp "$deps:out/core:out/stash" $(find $m/src -name '*.java') || { status=1; continue; }
  "$jdk/bin/jar" --create --file jars/$name.jar -C out/$m . -C $m/res .; echo "$name.jar $(stat -c %s jars/$name.jar)"
done
exit $status
