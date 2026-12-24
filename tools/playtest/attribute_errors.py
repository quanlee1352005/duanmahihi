"""Pair each new ERROR in the game server log with the bot action just before it.

    python tools/playtest/attribute_errors.py <error.log> <skip_errors> <bot.log>...

<skip_errors> is the number of ERROR entries already in the log before the run.
Bot logs are PlayBot logs; their "ACTION ..." lines carry HH:MM:SS times.
"""
import re
import sys

sys.stdout.reconfigure(encoding="utf-8")
log_path, skip = sys.argv[1], int(sys.argv[2])
err_re = re.compile(r"^\[\d{4}-\d\d-\d\d (\d\d:\d\d:\d\d) ERROR [^\]]*\] ?(.*)")

errors = []  # (time, header, first exception line)
lines = open(log_path, encoding="utf-8", errors="replace").read().splitlines()
seen = 0
for i, line in enumerate(lines):
    m = err_re.match(line)
    if not m:
        continue
    seen += 1
    if seen <= skip:
        continue
    exc = lines[i + 1].strip() if i + 1 < len(lines) else ""
    frame = next((l.strip() for l in lines[i + 2:i + 12] if "at nro." in l), "")
    errors.append((m.group(1), m.group(2), exc, frame))

actions = []  # (time, text)
for path in sys.argv[3:]:
    for line in open(path, encoding="utf-8", errors="replace"):
        m = re.match(r"^(\d\d:\d\d(?::\d\d)?) (ACTION .*|STEP .*|CRAWL map .*)", line)
        if m:
            t = m.group(1) if len(m.group(1)) == 8 else m.group(1) + ":00"
            actions.append((t, m.group(2).strip()))
actions.sort()

for t, head, exc, frame in errors:
    before = [a for a in actions if a[0] <= t]
    last = before[-1][1] if before else "(no bot action before it)"
    print(f"{t}  {exc[:120]}\n    {frame[:140]}\n    after: {last[:140]}")
print(f"{len(errors)} new error(s)")
