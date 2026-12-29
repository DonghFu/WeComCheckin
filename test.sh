#!/bin/bash
set -euo pipefail
cd "$(dirname "$0")"
TMP="$(mktemp -d)"
trap 'rm -rf "$TMP"' EXIT
javac -encoding UTF-8 -d "$TMP" src/DailyStats.java src/Punch.java src/Rules.java src/WeComPage.java \
  tests/fixtures/android/graphics/Rect.java tests/fixtures/android/view/accessibility/AccessibilityNodeInfo.java src/WakePolicy.java src/CalendarPlan.java \
  tests/fixtures/android/util/Base64.java src/Mail.java src/MailFormat.java src/Query.java src/ReplyRules.java src/Remote.java src/RetryPolicy.java tests/*.java
for test in RulesTest PageTest WakePolicyTest CalendarTest MailTest QueryTest StatsTest RemoteTest ReplyTest RetryTest; do java -cp "$TMP" "io.github.donghfu.checkin.$test"; done
