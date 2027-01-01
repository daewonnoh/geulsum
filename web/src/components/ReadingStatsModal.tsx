import React, { useMemo, useState } from 'react';
import { BarChart3, BookOpen, Calendar, ChevronDown, ChevronUp, Flame, X } from 'lucide-react';
import { useReaderStore } from '../store/useReaderStore';

function toDateKey(d: Date): string {
  const pad = (n: number) => String(n).padStart(2, '0');
  return `${d.getFullYear()}-${pad(d.getMonth() + 1)}-${pad(d.getDate())}`;
}

function formatDuration(sec: number): string {
  if (sec < 60) return `${sec}초`;
  const mins = Math.floor(sec / 60);
  const remSec = sec % 60;
  if (mins < 60) return remSec > 0 ? `${mins}분 ${remSec}초` : `${mins}분`;
  const hrs = Math.floor(mins / 60);
  const remMin = mins % 60;
  return remMin > 0 ? `${hrs}시간 ${remMin}분` : `${hrs}시간`;
}

function formatShortDuration(sec: number): string {
  if (sec <= 0) return '0분';
  if (sec < 60) return `${sec}초`;
  const mins = Math.round(sec / 60);
  if (mins < 60) return `${mins}분`;
  const hrs = Math.floor(mins / 60);
  const remMin = mins % 60;
  return remMin > 0 ? `${hrs}시간 ${remMin}분` : `${hrs}시간`;
}

export const ReadingStatsModal: React.FC = () => {
  const { statsOpen, setStatsOpen, readingLogs } = useReaderStore();
  const [rangeDays, setRangeDays] = useState<7 | 30>(7);
  const [metric, setMetric] = useState<'time' | 'sentences'>('time');
  const [heatmapOpen, setHeatmapOpen] = useState(true);
  const [selectedDayKey, setSelectedDayKey] = useState<string | null>(null);

  const dailyMap = useMemo(() => {
    const map = new Map<string, { durationSec: number; sentencesCount: number }>();
    for (const log of readingLogs) {
      const prev = map.get(log.dateKey) ?? { durationSec: 0, sentencesCount: 0 };
      prev.durationSec += log.durationSec;
      prev.sentencesCount += log.sentencesCount;
      map.set(log.dateKey, prev);
    }
    return map;
  }, [readingLogs]);

  const summary = useMemo(() => {
    const now = new Date();
    const todayKey = toDateKey(now);
    const todayData = dailyMap.get(todayKey) ?? { durationSec: 0, sentencesCount: 0 };

    const monthPrefix = todayKey.slice(0, 7); // YYYY-MM
    let monthSec = 0;
    let monthSent = 0;
    for (const [k, v] of dailyMap.entries()) {
      if (k.startsWith(monthPrefix)) {
        monthSec += v.durationSec;
        monthSent += v.sentencesCount;
      }
    }

    // Streak calculation (today or yesterday start)
    let streak = 0;
    const cursor = new Date(now.getFullYear(), now.getMonth(), now.getDate());
    if (!dailyMap.has(toDateKey(cursor))) {
      cursor.setDate(cursor.getDate() - 1);
    }
    while (dailyMap.has(toDateKey(cursor)) && (dailyMap.get(toDateKey(cursor))?.durationSec ?? 0) > 0) {
      streak++;
      cursor.setDate(cursor.getDate() - 1);
    }

    return { todayData, monthSec, monthSent, streak };
  }, [dailyMap]);

  const chartDays = useMemo(() => {
    const now = new Date();
    const days: { dateKey: string; label: string; durationSec: number; sentencesCount: number }[] = [];
    for (let i = rangeDays - 1; i >= 0; i--) {
      const d = new Date(now.getFullYear(), now.getMonth(), now.getDate() - i);
      const key = toDateKey(d);
      const val = dailyMap.get(key) ?? { durationSec: 0, sentencesCount: 0 };
      const label = `${d.getMonth() + 1}/${d.getDate()}`;
      days.push({ dateKey: key, label, ...val });
    }
    return days;
  }, [dailyMap, rangeDays]);

  const maxChartVal = useMemo(() => {
    let m = 1;
    for (const d of chartDays) {
      const v = metric === 'time' ? d.durationSec : d.sentencesCount;
      if (v > m) m = v;
    }
    return m;
  }, [chartDays, metric]);

  const heatmapWeeks = useMemo(() => {
    const now = new Date();
    const totalDays = 84; // 12 weeks
    const cells: { dateKey: string; durationSec: number; sentencesCount: number }[] = [];
    for (let i = totalDays - 1; i >= 0; i--) {
      const d = new Date(now.getFullYear(), now.getMonth(), now.getDate() - i);
      const key = toDateKey(d);
      const val = dailyMap.get(key) ?? { durationSec: 0, sentencesCount: 0 };
      cells.push({ dateKey: key, ...val });
    }
    const weeks: typeof cells[] = [];
    for (let w = 0; w < 12; w++) {
      weeks.push(cells.slice(w * 7, w * 7 + 7));
    }
    return weeks;
  }, [dailyMap]);

  const docTotals = useMemo(() => {
    const map = new Map<string, { documentId: string; title: string; durationSec: number; sentencesCount: number; updatedAt: number }>();
    for (const log of readingLogs) {
      const prev = map.get(log.documentId);
      if (prev) {
        prev.durationSec += log.durationSec;
        prev.sentencesCount += log.sentencesCount;
        prev.updatedAt = Math.max(prev.updatedAt, log.updatedAt);
        prev.title = log.documentTitle;
      } else {
        map.set(log.documentId, {
          documentId: log.documentId,
          title: log.documentTitle,
          durationSec: log.durationSec,
          sentencesCount: log.sentencesCount,
          updatedAt: log.updatedAt,
        });
      }
    }
    return Array.from(map.values()).sort((a, b) => b.durationSec - a.durationSec);
  }, [readingLogs]);

  if (!statsOpen) return null;

  const activeTooltipDay = selectedDayKey
    ? chartDays.find((d) => d.dateKey === selectedDayKey) ?? null
    : chartDays[chartDays.length - 1] ?? null;

  const getHeatColor = (sec: number): string => {
    if (sec <= 0) return 'var(--surface-2)';
    if (sec < 120) return 'rgba(99, 102, 241, 0.28)';
    if (sec < 600) return 'rgba(99, 102, 241, 0.52)';
    if (sec < 1800) return 'rgba(79, 70, 229, 0.78)';
    return '#4338CA';
  };

  return (
    <div
      className="fixed inset-0 z-50 flex items-center justify-center bg-black/50 p-4 backdrop-blur-[2px]"
      onClick={() => setStatsOpen(false)}
    >
      <div
        className="geulsum-scroll max-h-[88vh] w-full max-w-2xl overflow-y-auto rounded-2xl border p-6 shadow-2xl"
        style={{ background: 'var(--surface)', borderColor: 'var(--border)', color: 'var(--ink)' }}
        onClick={(e) => e.stopPropagation()}
      >
        {/* Header */}
        <div className="mb-5 flex items-center justify-between">
          <div className="flex items-center gap-2">
            <BarChart3 className="h-5 w-5" style={{ color: 'var(--accent)' }} />
            <div>
              <h2 className="text-lg font-extrabold">독서 기록 대시보드</h2>
              <p className="text-[11px]" style={{ color: 'var(--muted)' }}>
                실제 낭독 시간과 완독 문장이 브라우저에 자동 기록됩니다
              </p>
            </div>
          </div>
          <button
            type="button"
            onClick={() => setStatsOpen(false)}
            className="rounded-lg p-1.5 hover:opacity-75"
            aria-label="닫기"
          >
            <X className="h-5 w-5" />
          </button>
        </div>

        {/* Summary 3 cards */}
        <div className="mb-5 grid grid-cols-3 gap-2.5">
          <div className="rounded-xl border p-3.5" style={{ borderColor: 'var(--border)', background: 'var(--bg)' }}>
            <div className="text-[11px] font-semibold" style={{ color: 'var(--muted)' }}>오늘 독서량</div>
            <div className="mt-1 text-base font-extrabold" style={{ color: 'var(--accent)' }}>
              {formatShortDuration(summary.todayData.durationSec)}
            </div>
            <div className="text-[11px]" style={{ color: 'var(--muted)' }}>
              {summary.todayData.sentencesCount.toLocaleString()}문장
            </div>
          </div>
          <div className="rounded-xl border p-3.5" style={{ borderColor: 'var(--border)', background: 'var(--bg)' }}>
            <div className="flex items-center gap-1 text-[11px] font-semibold" style={{ color: 'var(--muted)' }}>
              <Flame className="h-3.5 w-3.5 text-orange-500" />
              연속 독서일
            </div>
            <div className="mt-1 text-base font-extrabold">
              {summary.streak}일
            </div>
            <div className="text-[11px]" style={{ color: 'var(--muted)' }}>
              {summary.streak > 0 ? '꾸준히 듣는 중' : '오늘 첫 낭독 시작'}
            </div>
          </div>
          <div className="rounded-xl border p-3.5" style={{ borderColor: 'var(--border)', background: 'var(--bg)' }}>
            <div className="text-[11px] font-semibold" style={{ color: 'var(--muted)' }}>이번 달 누적</div>
            <div className="mt-1 text-base font-extrabold">
              {formatShortDuration(summary.monthSec)}
            </div>
            <div className="text-[11px]" style={{ color: 'var(--muted)' }}>
              {summary.monthSent.toLocaleString()}문장
            </div>
          </div>
        </div>

        {/* 7 / 30 Day Prism Bar Chart */}
        <section className="mb-5 rounded-xl border p-4" style={{ borderColor: 'var(--border)', background: 'var(--bg)' }}>
          <div className="mb-3 flex flex-wrap items-center justify-between gap-2">
            <div className="flex items-center gap-1.5">
              {([7, 30] as const).map((d) => (
                <button
                  key={d}
                  type="button"
                  onClick={() => setRangeDays(d)}
                  className="rounded-lg border px-2.5 py-1 text-xs font-bold transition"
                  style={{
                    borderColor: rangeDays === d ? 'var(--accent)' : 'var(--border)',
                    background: rangeDays === d ? 'var(--accent)' : 'var(--surface)',
                    color: rangeDays === d ? '#fff' : 'var(--ink)',
                  }}
                >
                  최근 {d}일
                </button>
              ))}
            </div>
            <div className="flex items-center gap-1.5">
              {(
                [
                  { id: 'time', label: '시간' },
                  { id: 'sentences', label: '문장' },
                ] as const
              ).map((m) => (
                <button
                  key={m.id}
                  type="button"
                  onClick={() => setMetric(m.id)}
                  className="rounded-lg border px-2.5 py-1 text-xs font-bold transition"
                  style={{
                    borderColor: metric === m.id ? 'var(--accent)' : 'var(--border)',
                    background: metric === m.id ? 'var(--footnote-bg)' : 'var(--surface)',
                    color: metric === m.id ? 'var(--accent)' : 'var(--muted)',
                  }}
                >
                  {m.label}
                </button>
              ))}
            </div>
          </div>

          {activeTooltipDay && (
            <div className="mb-2 flex items-center justify-between text-[11px]" style={{ color: 'var(--muted)' }}>
              <span>선택 날짜: <strong style={{ color: 'var(--ink)' }}>{activeTooltipDay.dateKey}</strong></span>
              <span>
                {formatDuration(activeTooltipDay.durationSec)} · {activeTooltipDay.sentencesCount}문장
              </span>
            </div>
          )}

          <div className="flex h-36 items-end gap-1 pt-2">
            {chartDays.map((day) => {
              const rawVal = metric === 'time' ? day.durationSec : day.sentencesCount;
              const pct = rawVal > 0 ? Math.max(8, Math.round((rawVal / maxChartVal) * 100)) : 3;
              const isSelected = activeTooltipDay?.dateKey === day.dateKey;
              return (
                <button
                  key={day.dateKey}
                  type="button"
                  onClick={() => setSelectedDayKey(day.dateKey)}
                  onMouseEnter={() => setSelectedDayKey(day.dateKey)}
                  className="group flex h-full flex-1 flex-col items-center justify-end gap-1"
                  title={`${day.dateKey}: ${formatDuration(day.durationSec)} (${day.sentencesCount}문장)`}
                >
                  <div
                    className="w-full rounded-t-md transition-all"
                    style={{
                      height: `${pct}%`,
                      background:
                        rawVal > 0
                          ? 'linear-gradient(180deg, #22D3EE 0%, #6366F1 55%, #A855F7 100%)'
                          : 'var(--surface-2)',
                      opacity: isSelected ? 1 : rawVal > 0 ? 0.82 : 0.45,
                    }}
                  />
                  {rangeDays === 7 && (
                    <span className="text-[10px] tabular-nums" style={{ color: isSelected ? 'var(--accent)' : 'var(--muted)' }}>
                      {day.label}
                    </span>
                  )}
                </button>
              );
            })}
          </div>
        </section>

        {/* Collapsible 12-week Reading Heatmap */}
        <section className="mb-5 rounded-xl border p-4" style={{ borderColor: 'var(--border)', background: 'var(--bg)' }}>
          <button
            type="button"
            onClick={() => setHeatmapOpen((v) => !v)}
            className="flex w-full items-center justify-between text-xs font-bold"
          >
            <span className="flex items-center gap-1.5">
              <Calendar className="h-3.5 w-3.5" style={{ color: 'var(--accent)' }} />
              12주 독서 잔디
            </span>
            {heatmapOpen ? <ChevronUp className="h-4 w-4" /> : <ChevronDown className="h-4 w-4" />}
          </button>

          {heatmapOpen && (
            <div className="mt-3 overflow-x-auto">
              <div className="grid grid-cols-12 gap-1.5">
                {heatmapWeeks.map((week, wIdx) => (
                  <div key={wIdx} className="grid grid-rows-7 gap-1.5">
                    {week.map((cell) => (
                      <div
                        key={cell.dateKey}
                        className="aspect-square w-full rounded-[3px] border border-black/5"
                        style={{ background: getHeatColor(cell.durationSec) }}
                        title={`${cell.dateKey}: ${formatDuration(cell.durationSec)} (${cell.sentencesCount}문장)`}
                      />
                    ))}
                  </div>
                ))}
              </div>
            </div>
          )}
        </section>

        {/* Per-document Cumulative Stats */}
        <section className="rounded-xl border p-4" style={{ borderColor: 'var(--border)', background: 'var(--bg)' }}>
          <h3 className="mb-2.5 flex items-center gap-1.5 text-xs font-bold">
            <BookOpen className="h-3.5 w-3.5" style={{ color: 'var(--accent)' }} />
            문서별 누적 독서 기록
          </h3>
          {docTotals.length === 0 ? (
            <p className="py-4 text-center text-xs" style={{ color: 'var(--muted)' }}>
              아직 기록된 독서 내역이 없습니다. 문서를 재생하면 자동으로 집계됩니다.
            </p>
          ) : (
            <ul className="space-y-2">
              {docTotals.map((item) => (
                <li
                  key={item.documentId}
                  className="flex items-center justify-between gap-3 rounded-lg border px-3 py-2 text-xs"
                  style={{ borderColor: 'var(--border)', background: 'var(--surface)' }}
                >
                  <span className="min-w-0 flex-1 truncate font-semibold">{item.title}</span>
                  <span className="shrink-0 font-bold tabular-nums" style={{ color: 'var(--accent)' }}>
                    {formatShortDuration(item.durationSec)} · {item.sentencesCount}문장
                  </span>
                </li>
              ))}
            </ul>
          )}
        </section>
      </div>
    </div>
  );
};
