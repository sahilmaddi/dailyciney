import { useState } from 'react';

/** Displays a half-star rating (1..10 half-stars) as ★★★½. */
export function StarsText({ rating, className = '' }: { rating: number | null | undefined; className?: string }) {
  if (!rating) return null;
  const full = Math.floor(rating / 2);
  const half = rating % 2 === 1;
  return (
    <span className={`whitespace-nowrap tracking-tight text-amber-400 ${className}`} aria-label={`${rating / 2} out of 5 stars`}>
      {'★'.repeat(full)}
      {half ? '½' : ''}
    </span>
  );
}

function StarShape({ fill }: { fill: 0 | 0.5 | 1 }) {
  return (
    <svg viewBox="0 0 24 24" className="h-full w-full" aria-hidden="true">
      <defs>
        <clipPath id="half-star-clip">
          <rect x="0" y="0" width="12" height="24" />
        </clipPath>
      </defs>
      <path
        d="M12 2.5l2.9 6.1 6.6.8-4.9 4.6 1.3 6.6L12 17.3l-5.9 3.3 1.3-6.6-4.9-4.6 6.6-.8z"
        className="fill-zinc-700"
      />
      {fill > 0 && (
        <path
          d="M12 2.5l2.9 6.1 6.6.8-4.9 4.6 1.3 6.6L12 17.3l-5.9 3.3 1.3-6.6-4.9-4.6 6.6-.8z"
          className="fill-amber-400"
          clipPath={fill === 0.5 ? 'url(#half-star-clip)' : undefined}
        />
      )}
    </svg>
  );
}

/**
 * Five stars, rated in halves: the left half of a star gives ½. Clicking the current rating again clears it.
 * Arrow keys adjust by half a star when focused.
 */
export function StarInput({
  value,
  onChange,
  size = 32,
  label = 'Rating',
}: {
  value: number | null;
  onChange: (rating: number | null) => void;
  size?: number;
  label?: string;
}) {
  const [hover, setHover] = useState<number | null>(null);
  const shown = hover ?? value ?? 0;

  return (
    <div
      role="slider"
      tabIndex={0}
      aria-label={label}
      aria-valuemin={0}
      aria-valuemax={5}
      aria-valuenow={(value ?? 0) / 2}
      aria-valuetext={value ? `${value / 2} stars` : 'Not rated'}
      onKeyDown={(e) => {
        if (e.key === 'ArrowRight' || e.key === 'ArrowUp') {
          e.preventDefault();
          onChange(Math.min(10, (value ?? 0) + 1));
        } else if (e.key === 'ArrowLeft' || e.key === 'ArrowDown') {
          e.preventDefault();
          const next = (value ?? 0) - 1;
          onChange(next <= 0 ? null : next);
        } else if (e.key === 'Backspace' || e.key === 'Delete') {
          onChange(null);
        }
      }}
      onMouseLeave={() => setHover(null)}
      className="inline-flex rounded-md focus-visible:outline-2 focus-visible:outline-amber-400"
    >
      {[1, 2, 3, 4, 5].map((star) => {
        const fill: 0 | 0.5 | 1 = shown >= star * 2 ? 1 : shown === star * 2 - 1 ? 0.5 : 0;
        return (
          <span key={star} className="relative" style={{ width: size, height: size }}>
            <StarShape fill={fill} />
            {[star * 2 - 1, star * 2].map((v, i) => (
              <button
                key={v}
                type="button"
                tabIndex={-1}
                aria-label={`${v / 2} stars`}
                onMouseEnter={() => setHover(v)}
                onClick={() => onChange(value === v ? null : v)}
                className={`absolute top-0 h-full w-1/2 ${i === 0 ? 'left-0' : 'right-0'}`}
              />
            ))}
          </span>
        );
      })}
    </div>
  );
}
