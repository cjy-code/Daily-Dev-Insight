#!/usr/bin/env sh
# JaCoCo CSV를 계층(Controller/Service/Repository/Entity)별 라인·브랜치 커버리지 Markdown 표로 출력합니다.
# 사용법: sh scripts/coverage-summary.sh [build/reports/jacoco/test/jacocoTestReport.csv]
# (config, dto, Application 클래스는 build.gradle의 jacocoExcludes로 이미 제외된 상태)
CSV="${1:-build/reports/jacoco/test/jacocoTestReport.csv}"

if [ ! -f "$CSV" ]; then
  echo "JaCoCo CSV not found: $CSV" >&2
  exit 1
fi

awk -F, '
function layer(pkg) {
  if (pkg ~ /controller$/) return "Controller"
  if (pkg ~ /service$/) return "Service"
  if (pkg ~ /repository$/) return "Repository"
  if (pkg ~ /entity$/) return "Entity"
  return "Other"
}
function pct(covered, missed) { return (covered + missed) == 0 ? "-" : sprintf("%.1f%%", 100 * covered / (covered + missed)) }
NR > 1 {
  l = layer($2)
  lm[l] += $8; lc[l] += $9; bm[l] += $6; bc[l] += $7
  tlm += $8; tlc += $9; tbm += $6; tbc += $7
}
END {
  print "| 계층 | 라인 | 브랜치 |"
  print "|------|------|--------|"
  n = split("Controller Service Repository Entity Other", order, " ")
  for (i = 1; i <= n; i++) {
    l = order[i]
    if ((lm[l] + lc[l]) > 0) printf "| %s | %s (%d/%d) | %s |\n", l, pct(lc[l], lm[l]), lc[l], lc[l] + lm[l], pct(bc[l], bm[l])
  }
  printf "| **전체** | **%s** (%d/%d) | **%s** |\n", pct(tlc, tlm), tlc, tlc + tlm, pct(tbc, tbm)
}' "$CSV"
