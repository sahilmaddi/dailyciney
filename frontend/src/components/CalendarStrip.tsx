import { useEffect, useRef } from 'react';
import { CalendarDays } from 'lucide-react';
import type { CalendarDay } from '../types';
import { formatShortDay } from '../utils';

interface CalendarStripProps {
  days: CalendarDay[];
  today: string;
  selectedDate: string;
  onSelectDate: (date: string) => void;
}

export function CalendarStrip({
  days,
  today,
  selectedDate,
  onSelectDate,
}: CalendarStripProps) {
  const railRef = useRef<HTMLDivElement>(null);
  const firstDay = days[0]?.date;

  // Start with "Today" in view (on narrow screens it is otherwise scrolled off to the right).
  useEffect(() => {
    const rail = railRef.current;
    const el = rail?.querySelector<HTMLElement>('[data-today="true"]');
    if (rail && el) {
      rail.scrollLeft = Math.max(0, el.offsetLeft - rail.clientWidth / 2 + el.clientWidth / 2);
    }
  }, [firstDay, today]);

  return (
    <section className="rounded-2xl border border-zinc-800/90 bg-zinc-900/50 p-4">
      <div className="mb-3 flex flex-wrap items-center justify-between gap-2">
        <div className="flex items-center gap-2">
          <CalendarDays className="h-4 w-4 text-amber-400" />
          <h2 className="text-sm font-semibold text-zinc-100">
            Global Daily Theatrical Release Calendar
          </h2>
          <span className="text-xs text-zinc-400">
            Click any day to inspect every theatrical release worldwide
          </span>
        </div>

        {selectedDate && (
          <button
            type="button"
            onClick={() => onSelectDate('')}
            className="text-xs font-medium text-amber-300 hover:text-amber-200"
          >
            Clear date filter ({selectedDate})
          </button>
        )}
      </div>

      <div ref={railRef} className="relative flex gap-2 overflow-x-auto pb-2">
        {days.map((day) => {
          const { weekday, dayNum, month } = formatShortDay(day.date);
          const isToday = day.date === today;
          const isSelected = day.date === selectedDate;
          const hasMovies = day.movieCount > 0;

          return (
            <button
              key={day.date}
              type="button"
              data-today={isToday ? 'true' : undefined}
              aria-pressed={isSelected}
              onClick={() => onSelectDate(isSelected ? '' : day.date)}
              className={`flex min-w-[74px] shrink-0 flex-col items-center rounded-xl border px-3 py-2.5 transition ${
                isSelected
                  ? 'border-amber-400 bg-amber-400/15 text-amber-200 shadow-lg shadow-amber-500/10'
                  : isToday
                  ? 'border-amber-500/50 bg-zinc-900 text-zinc-100 hover:border-amber-400'
                  : hasMovies
                  ? 'border-zinc-800 bg-zinc-950/70 text-zinc-200 hover:border-zinc-600'
                  : 'border-zinc-900 bg-zinc-950/30 text-zinc-500 hover:border-zinc-800'
              }`}
            >
              <span className="text-[10px] uppercase tracking-wider text-zinc-400">
                {isToday ? 'Today' : weekday}
              </span>
              <span className="mt-0.5 text-lg font-bold leading-none">{dayNum}</span>
              <span className="mt-0.5 text-[10px] text-zinc-400">{month}</span>
              <span
                className={`mt-1.5 rounded-full px-2 py-0.5 font-mono-code text-[10px] ${
                  day.movieCount > 0
                    ? isSelected
                      ? 'bg-amber-400/30 text-amber-200'
                      : 'bg-zinc-800 text-amber-300'
                    : 'bg-zinc-900 text-zinc-600'
                }`}
              >
                {day.movieCount} {day.movieCount === 1 ? 'film' : 'films'}
              </span>
            </button>
          );
        })}
      </div>
    </section>
  );
}
