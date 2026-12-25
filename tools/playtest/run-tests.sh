#!/usr/bin/env bash
# Integration test: build, start login + game server against a local DB,
# run the bots, fail on exploits, quest regressions or new server errors.
#
#   tools/playtest/run-tests.sh
#
# Needs: JDK 17, Maven, a MySQL/MariaDB with db/ngocrong.sql imported.
# Env:   JAVA (default java), MVN (default mvn), MYSQL (default "mysql -uroot"),
#        DB (default channro), SKIP_BUILD=1, QUEST_MINUTES (default 5),
#        LOGIN_PORT (default 3105; set another one when 3105 is used by something else)
#        DEEP=1 adds: map/NPC crawl (normal + admin teleport), login edge cases,
#        LOAD_BOTS parallel players (default 5, server.maxperip is 5), save check.
#        CRAWL_MINUTES (default 25) bounds the admin crawl.
set -uo pipefail

root="$(cd "$(dirname "$0")/../.." && pwd)"
cd "$root"
JAVA="${JAVA:-java}"
MVN="${MVN:-mvn}"
MYSQL="${MYSQL:-mysql -uroot}"
DB="${DB:-channro}"
QUEST_MINUTES="${QUEST_MINUTES:-5}"
LOGIN_PORT="${LOGIN_PORT:-3105}"
out="$root/target/test-run"
rm -rf "$out" # no stale logs/reports from an earlier run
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

port_open "$LOGIN_PORT" && { echo "FAIL: port $LOGIN_PORT already in use; stop that program or set LOGIN_PORT"; exit 1; }
(cd server/login && exec "$JAVA" -Dfile.encoding=UTF-8 -Dserver.port="$LOGIN_PORT" -jar target/login-server.jar < /dev/null > "$out/login.out" 2>&1) &
pids+=($!)
wait_port "$LOGIN_PORT" || { echo "FAIL: login server did not start (see $out/login.out)"; exit 1; }
(cd server/game && exec "$JAVA" -Xmx2g -Dfile.encoding=UTF-8 -Dlogin.port="$LOGIN_PORT" -jar target/game-server.jar < /dev/null > "$out/game.out" 2>&1) &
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
# saved on logout: DB data_task is [count, taskId, index]
want=$(grep -o "SUMMARY task=[0-9]* .* sub=[0-9]*" "$out/quest.log" | sed -E 's/SUMMARY task=([0-9]+) .* sub=([0-9]+)/\1,\2/')
got=$(sql "SELECT data_task FROM player WHERE name='$char'" | sed -E 's/\[[0-9]+,([0-9]+),([0-9]+)\]/\1,\2/')
if [ -n "$want" ] && [ "$want" = "$got" ]; then pass "quest progress saved ($got)"; else fail "quest progress not saved: bot $want, DB $got"; fi
steps=$(grep -o "STEPS DONE {.*}" "$out/quest.log" | grep -o "=1" | wc -l)
if [ "$steps" -ge 6 ]; then pass "quest steps done: $steps"; else fail "only $steps quest steps in $QUEST_MINUTES min (see $out/quest.log)"; fi
grep -q "Nhiệm vụ chỉ tới map" "$out/quest.log" && fail "quest 3.1 still points to an unreachable map (B05)"
grep -q "Bot dừng vì lỗi" "$out/quest.log" && fail "bot crashed (see $out/quest.log)"

# --- admin path still works ----------------------------------------------------
"$JAVA" -Dfile.encoding=UTF-8 tools/playtest/PlayBot.java admin1 1 x -1 tools/playtest/maps.tsv "$out/admin.log" > /dev/null 2>&1
sleep 4
grep -q "ADMIN boss teleport OK" "$out/admin.log" && pass "admin boss teleport" || warn "admin boss teleport not confirmed (no live boss?)"

if [ "${DEEP:-0}" = 1 ]; then
  # --- crawl: every map, every NPC, menu options two levels deep -------------------
  e_before=$(grep -c ERROR "$err_log")
  sql "UPDATE player SET data_location='[300,336,21]', data_point='[0,100,100,0,0,1000,200,0,2000,1000,10,2000,200]' WHERE name='$char'"
  bot -2 "$out/crawl.log" -Dbot.crawlMinutes=8
  "$JAVA" -Dfile.encoding=UTF-8 -Dstdout.encoding=UTF-8 -Dbot.teleport=true -Dbot.crawlMinutes="${CRAWL_MINUTES:-25}" \
    tools/playtest/PlayBot.java admin1 1 x -2 tools/playtest/maps.tsv "$out/crawl-admin.log" > /dev/null 2>&1
  sleep 4
  echo "crawl: $(grep -h 'CRAWL done' "$out"/crawl*.log | tr '\n' ' ')"
  python tools/playtest/attribute_errors.py "$err_log" "$e_before" "$out"/crawl*.log > "$out/crawl-errors.txt"
  n=$(tail -1 "$out/crawl-errors.txt" | cut -d' ' -f1)
  [ "$n" = 0 ] && pass "crawl: no server errors" || fail "crawl: $n server errors (see $out/crawl-errors.txt)"

  # --- login edge cases ---------------------------------------------------------------
  login_case() { # login_case <name> <user> <pass> <expected popup text>
    "$JAVA" -Dfile.encoding=UTF-8 -Dstdout.encoding=UTF-8 tools/playtest/PlayBot.java "$2" "$3" "$char" 0 tools/playtest/maps.tsv "$out/login-$1.log" > /dev/null 2>&1
    sleep 4
    if grep -q "Không vào được game" "$out/login-$1.log" && grep -qi "$4" "$out/login-$1.log"; then pass "login $1 refused"; else fail "login $1 (see $out/login-$1.log)"; fi
  }
  login_case wrong-pass "$user" wrongpass "không chính xác\|sai\|không đúng"
  login_case no-account nobody_9z 123456 "không chính xác\|sai\|không đúng\|không tồn tại"
  sql "INSERT INTO account (username, password, active, ban) SELECT 'playtest_ban', '123456', 1, 1 FROM DUAL WHERE NOT EXISTS (SELECT 1 FROM account WHERE username='playtest_ban')"
  login_case banned playtest_ban 123456 "khóa"
  # same account twice at once: the server must keep running and refuse or replace one session
  bot 1 "$out/double-a.log" & da=$!
  sleep 8
  bot 1 "$out/double-b.log"
  wait $da
  port_open 14445 && pass "double login: server alive" || fail "double login killed the server"

  # --- several players at once --------------------------------------------------------
  n_bots=${LOAD_BOTS:-5}
  for i in $(seq 2 $((n_bots + 1))); do
    u=$(printf "playtest%02d" "$i")
    sql "INSERT INTO account (username, password, active) SELECT '$u', '123456', 1 FROM DUAL WHERE NOT EXISTS (SELECT 1 FROM account WHERE username='$u')"
  done
  # chars from an earlier run: back to quest 0, full HP/MP (new chars start at task 20, B06)
  sql "UPDATE player SET data_task='[0,0,0]', data_location='[100,384,39]',
       data_point='[0,100,100,0,0,1000,200,0,2000,1000,10,2000,200]' WHERE name LIKE 'botld%'"
  e_before=$(grep -c ERROR "$err_log")
  lp=()
  for i in $(seq 2 $((n_bots + 1))); do
    u=$(printf "playtest%02d" "$i") c=$(printf "botld%02d" "$i")
    "$JAVA" -Dfile.encoding=UTF-8 -Dstdout.encoding=UTF-8 tools/playtest/PlayBot.java "$u" 123456 "$c" 3 tools/playtest/maps.tsv "$out/load-$i.log" > /dev/null 2>&1 &
    lp+=($!)
    sleep 3 # AntiLogin: one login per IP every few seconds
  done
  wait "${lp[@]}"
  sleep 4
  in_game=$(grep -l "^.* MAP " "$out"/load-*.log | wc -l)
  [ "$in_game" -eq "$n_bots" ] && pass "load: $in_game/$n_bots bots in game" || fail "load: only $in_game/$n_bots bots got in game"
  python tools/playtest/attribute_errors.py "$err_log" "$e_before" "$out"/load-*.log > "$out/load-errors.txt"
  n=$(tail -1 "$out/load-errors.txt" | cut -d' ' -f1)
  [ "$n" = 0 ] && pass "load: no server errors" || fail "load: $n server errors (see $out/load-errors.txt)"
fi

# --- fuzz ------------------------------------------------------------------------
"$JAVA" -Dfile.encoding=UTF-8 tools/playtest/FuzzBot.java "$user" "$pass" "$out/fuzz.log" > /dev/null 2>&1
port_open 14445 && pass "server alive after fuzz" || fail "server died during fuzz"
sleep 2
new_errors=$(( $(grep -c ERROR "$err_log") - err0 ))
if [ "$new_errors" -eq 0 ]; then pass "no new server errors"; else
  fail "$new_errors new ERROR entries in $err_log"
  python tools/playtest/attribute_errors.py "$err_log" "$err0" "$out"/*.log > "$out/new-errors.txt"
fi

# --- security ----------------------------------------------------------------------
# login server has no auth of its own: it must only be reachable from this machine
if (ss -ltn 2>/dev/null || netstat -an) | grep -qE "(0\.0\.0\.0|\*|\[::\]):$LOGIN_PORT[[:space:]]"; then
  fail "login server listens on all interfaces (port $LOGIN_PORT)"
else pass "login server bound to loopback only"; fi
grep -qiE 'password: [^*[:space:]]' "$out/login.out" && fail "login server printed a password (see $out/login.out)" || pass "no password in login server output"
# brute force: 5 wrong passwords, then the right one must still be refused (AntiLogin).
# Last test on purpose: it blocks 127.0.0.1 for 15 minutes until the server restarts.
for i in 1 2 3 4 5; do
  "$JAVA" -Dfile.encoding=UTF-8 -Dstdout.encoding=UTF-8 tools/playtest/PlayBot.java "$user" "wrong$i" "$char" 0 tools/playtest/maps.tsv "$out/brute-$i.log" > /dev/null 2>&1
done
"$JAVA" -Dfile.encoding=UTF-8 -Dstdout.encoding=UTF-8 tools/playtest/PlayBot.java "$user" "$pass" "$char" 0 tools/playtest/maps.tsv "$out/brute-ok.log" > /dev/null 2>&1
if grep -q "Không vào được game" "$out/brute-ok.log" && grep -qi "quá nhiều lần" "$out/brute-ok.log"; then pass "brute force: blocked after 5 wrong passwords"
else fail "brute force: right password accepted after 5 wrong ones (see $out/brute-ok.log)"; fi

echo "---"
echo "fails=$fails warns=$warns, logs in $out"
exit $(( fails > 0 ))
