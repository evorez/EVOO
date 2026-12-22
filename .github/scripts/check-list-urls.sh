#!/usr/bin/env bash
# Verifies that every filter-list URL offered in the app is reachable and looks like a filter list.
set -u
out=""
grep -o 'https://[^"]*\.txt' core/blocker/src/main/kotlin/in/evorez/browser/blocker/FilterListCatalog.kt | while read -r url; do
  body=$(curl -sSfL --max-time 60 "$url" 2>/dev/null)
  if [ $? -eq 0 ] && printf '%s' "$body" | head -5 | grep -Eq '^(\[Adblock|!)'; then
    echo "OK $url $(printf '%s' "$body" | wc -l) lines"
  else
    echo "FAIL $url"
  fi
done > list-urls.txt
level=notice
grep -q '^FAIL' list-urls.txt && level=warning
echo "::$level title=filter list URLs::$(sed ':a;N;$!ba;s/\n/%0A/g' list-urls.txt)"
