#!/usr/bin/env bash
# Integration test: build, start login + game server against a local DB,
# run the bots, fail on exploits, quest regressions or new server errors.
#
#   tools/playtest/run-tests.sh
#
# Needs: JDK 17, Maven, a MySQL/MariaDB with db/ngocrong.sql imported.
# Env:   JAVA (default java), MVN (default mvn), MYSQL (default "mysql -uroot"),
#        DB (default channro), SKIP_BUILD=1, QUEST_MINUTES (default 5)
set -uo pipefail

root="$(cd "$(dirname "$0")/../.." && pwd)"
cd "$root"
JAVA="${JAVA:-java}"
MVN="${MVN:-mvn}"
MYSQL="${MYSQL:-mysql -uroot}"
DB="${DB:-channro}"
QUEST_MINUTES="${QUEST_MINUTES:-5}"
out="$root/target/test-run"
mkdir -p "$out"
user=playtest01 pass=123456 char=botdau01
fails=0 warns=0
pids=()

sql() { $MYSQL -N "$DB" -e "$1"; }
fail() { echo "FAIL: $*"; fails=$((fails + 1)); }
warn() { echo "WARN: $*"; warns=$((warns + 1)); }
pass() { echo "PASS: $*"; }
port_open() { (echo > "/dev/tcp/127.0.0.1/$1") 2>/dev/null; }
wait_port() {
  for _ in $(seq 90); do port_open "$1" && return 0; sleep 2; done
  return 1
}
bot() { # bot <minutes> <log> [extra java args...]
  local minutes=$1 log=$2; shift 2
  "$JAVA" -Dfile.encoding=UTF-8 -Dstdout.encoding=UTF-8 "$@" tools/playtest/PlayBot.java \
    "$user" "$pass" "$char" "$minutes" tools/playtest/maps.tsv "$log" > /dev/null 2>&1
  sleep 4 # logout save + AntiLogin cool-down
}
reset_char() { # fresh quest state, full HP/MP, intro map, achievement 0 finished but not claimed
  sql "UPDATE player SET data_task='[0,0,0]', data_location='[100,384,39]',
       data_point='[0,100,100,0,0,1000,200,0,2000,1000,10,2000,200]',
       achivements=REGEXP_REPLACE(achivements, '\\{[^}]*\"id\":0\\}', '{\"receive\":0,\"count\":0,\"finish\":1,\"id\":0}')
       WHERE name='$char'"
}
cleanup() {
  for p in "${pids[@]}"; do kill "$p" 2>/dev/null; done
}
trap cleanup EXIT

# --- build -----------------------------------------------------------------
if [ "${SKIP_BUILD:-0}" != 1 ]; then
  "$MVN" -q -B -DskipTests package > "$out/build.log" 2>&1 || { echo "FAIL: mvn package (see $out/build.log)"; exit 1; }
fi
pass "build"

# --- servers ---------------------------------------------------------------
port_open 14445 && { echo "FAIL: port 14445 already in use, stop the running game server first"; exit 1; }
sql "INSERT INTO account (username, password, active)
     SELECT '$user', '$pass', 1 FROM DUAL WHERE NOT EXISTS (SELECT 1 FROM account WHERE username='$user')"
err_log=server/game/log/error.log
mkdir -p server/game/log && touch "$err_log"
err0=$(grep -c ERROR "$err_log")

if ! port_open 3105; then
  (cd server/login && exec "$JAVA" -Dfile.encoding=UTF-8 -jar target/login-server.jar < /dev/null > "$out/login.out" 2>&1) &
  pids+=($!)
  wait_port 3105 || { echo "FAIL: login server did not start (see $out/login.out)"; exit 1; }
fi
(cd server/game && exec "$JAVA" -Xmx2g -Dfile.encoding=UTF-8 -jar target/game-server.jar < /dev/null > "$out/game.out" 2>&1) &
pids+=($!)
wait_port 14445 || { echo "FAIL: game server did not start (see $out/game.out)"; exit 1; }
sleep 5
pass "servers up"

# --- character ---------------------------------------------------------------
if [ -z "$(sql "SELECT id FROM player WHERE name='$char'")" ]; then
  bot 0 "$out/create-char.log"
fi
pid=$(sql "SELECT id FROM player WHERE name='$char'")
[ -n "$pid" ] || { echo "FAIL: could not create test character (see $out/create-char.log)"; exit 1; }

# --- exploits (B01 B02 B03 B04 B20) -----------------------------------------
reset_char
bot 0 "$out/exploit-1.log" "-Dbot.playerId=$pid"   # leaves an off-map move behind
bot 0 "$out/exploit-2.log" "-Dbot.playerId=$pid"   # reads it back (B03)
if grep -h "FINDING: EXPLOIT" "$out"/exploit-*.log; then fail "exploits still open"; else pass "no exploit reproduced"; fi
grep -h "B20:" "$out/exploit-1.log" | grep -q "chưa kiểm được" && warn "B20 not exercised (no finished achievement)"

# --- quest from a fresh character (B05 regression) ---------------------------
reset_char
bot "$QUEST_MINUTES" "$out/quest.log"
steps=$(grep -o "STEPS DONE {.*}" "$out/quest.log" | grep -o "=1" | wc -l)
if [ "$steps" -ge 6 ]; then pass "quest steps done: $steps"; else fail "only $steps quest steps in $QUEST_MINUTES min (see $out/quest.log)"; fi
grep -q "Nhiệm vụ chỉ tới map" "$out/quest.log" && fail "quest 3.1 still points to an unreachable map (B05)"
grep -q "Bot dừng vì lỗi" "$out/quest.log" && fail "bot crashed (see $out/quest.log)"

# --- admin path still works ----------------------------------------------------
"$JAVA" -Dfile.encoding=UTF-8 tools/playtest/PlayBot.java admin1 1 x -1 tools/playtest/maps.tsv "$out/admin.log" > /dev/null 2>&1
sleep 4
grep -q "ADMIN boss teleport OK" "$out/admin.log" && pass "admin boss teleport" || warn "admin boss teleport not confirmed (no live boss?)"

# --- fuzz ------------------------------------------------------------------------
"$JAVA" -Dfile.encoding=UTF-8 tools/playtest/FuzzBot.java "$user" "$pass" "$out/fuzz.log" > /dev/null 2>&1
port_open 14445 && pass "server alive after fuzz" || fail "server died during fuzz"
sleep 2
new_errors=$(( $(grep -c ERROR "$err_log") - err0 ))
if [ "$new_errors" -eq 0 ]; then pass "no new server errors"; else
  fail "$new_errors new ERROR entries in $err_log"
  tail -n +1 "$err_log" | grep -A2 ERROR | tail -30 > "$out/new-errors.txt"
fi

echo "---"
echo "fails=$fails warns=$warns, logs in $out"
exit $(( fails > 0 ))
