#!/bin/bash
# Starts PeerChat. Everything after the command is passed on, e.g.  peerchat --port 8889 --console
#
# It looks for peerchat.jar next to this script (installed), in ../target (project folder after "mvn package"),
# or at the path in $PEERCHAT_JAR. The extra Java option only removes a harmless warning from the SQLite library.
set -u

source_path="${BASH_SOURCE[0]}"
while [ -h "$source_path" ]; do   # follow symbolic links, such as ~/.local/bin/peerchat
    link_dir="$(cd -P "$(dirname "$source_path")" && pwd)"
    source_path="$(readlink "$source_path")"
    case "$source_path" in /*) ;; *) source_path="$link_dir/$source_path" ;; esac
done
here="$(cd -P "$(dirname "$source_path")" && pwd)"

jar="${PEERCHAT_JAR:-}"
if [ -z "$jar" ]; then
    for candidate in "$here/peerchat.jar" "$here/../target/peerchat.jar"; do
        if [ -f "$candidate" ]; then jar="$candidate"; break; fi
    done
fi
if [ -z "$jar" ] || [ ! -f "$jar" ]; then
    echo "PeerChat: peerchat.jar was not found next to $source_path (build it with: mvn package -DskipTests)" >&2
    exit 1
fi

java_cmd="java"
if [ -n "${JAVA_HOME:-}" ] && [ -x "$JAVA_HOME/bin/java" ]; then java_cmd="$JAVA_HOME/bin/java"; fi
if ! command -v "$java_cmd" >/dev/null 2>&1; then
    echo "PeerChat needs Java 21 or newer. On Debian/Ubuntu: sudo apt install openjdk-21-jre" >&2
    exit 1
fi
major="$("$java_cmd" -version 2>&1 | head -n 1 | sed -E 's/^[^"]*"([0-9]+).*/\1/')"
case "$major" in
    ''|*[!0-9]*) ;;   # could not read the version: try anyway
    *) if [ "$major" -lt 21 ]; then
           echo "PeerChat needs Java 21 or newer, but found Java $major." >&2
           exit 1
       fi ;;
esac

exec "$java_cmd" --enable-native-access=ALL-UNNAMED -jar "$jar" "$@"
