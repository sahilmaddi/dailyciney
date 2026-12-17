import { useEffect, useRef, useState } from 'react';
import { Plus, Trash2, X } from 'lucide-react';
import { api } from '../api';
import type { ReleaseType } from '../types';

interface AddMovieModalProps {
  open: boolean;
  defaultDate: string;
  onClose: () => void;
  onCreated: () => void;
}

interface ReleaseRow {
  countryCode: string;
  releaseDate: string;
  releaseType: ReleaseType;
  certification: string;
  note: string;
}

function emptyRow(countryCode: string, releaseDate: string): ReleaseRow {
  return { countryCode, releaseDate, releaseType: 'THEATRICAL', certification: '', note: '' };
}

export function AddMovieModal({
  open,
  defaultDate,
  onClose,
  onCreated,
}: AddMovieModalProps) {
  const [title, setTitle] = useState('');
  const [originalTitle, setOriginalTitle] = useState('');
  const [originalLanguage, setOriginalLanguage] = useState('en');
  const [genres, setGenres] = useState('Drama');
  const [runtimeMinutes, setRuntimeMinutes] = useState('120');
  const [director, setDirector] = useState('');
  const [castSummary, setCastSummary] = useState('');
  const [overview, setOverview] = useState('');
  const [posterUrl, setPosterUrl] = useState('');
  const [releases, setReleases] = useState<ReleaseRow[]>([emptyRow('US', defaultDate)]);
  const [submitting, setSubmitting] = useState(false);
  const [error, setError] = useState<string | null>(null);

  // The server's "today" arrives after the first render (and changes at midnight): move rows that still
  // carry the old default date along with it, but never touch a date the user picked.
  const lastDefault = useRef(defaultDate);
  useEffect(() => {
    const previous = lastDefault.current;
    lastDefault.current = defaultDate;
    if (previous === defaultDate) return;
    setReleases((prev) =>
      prev.map((r) => (r.releaseDate === previous ? { ...r, releaseDate: defaultDate } : r))
    );
  }, [defaultDate]);

  useEffect(() => {
    if (open) setError(null);
  }, [open]);

  // Close with Escape
  useEffect(() => {
    if (!open) return;
    const onKey = (e: KeyboardEvent) => {
      if (e.key === 'Escape' && !submitting) onClose();
    };
    window.addEventListener('keydown', onKey);
    return () => window.removeEventListener('keydown', onKey);
  }, [open, submitting, onClose]);

  if (!open) return null;

  function resetForm() {
    setTitle('');
    setOriginalTitle('');
    setOriginalLanguage('en');
    setGenres('Drama');
    setRuntimeMinutes('120');
    setDirector('');
    setCastSummary('');
    setOverview('');
    setPosterUrl('');
    setReleases([emptyRow('US', defaultDate)]);
  }

  function addReleaseRow() {
    setReleases((prev) => [...prev, emptyRow('IN', prev[prev.length - 1]?.releaseDate || defaultDate)]);
  }

  function updateRow(idx: number, patch: Partial<ReleaseRow>) {
    setReleases((prev) => prev.map((r, i) => (i === idx ? { ...r, ...patch } : r)));
  }

  function removeRow(idx: number) {
    setReleases((prev) => prev.filter((_, i) => i !== idx));
  }

  async function handleSubmit(e: React.FormEvent) {
    e.preventDefault();
    setSubmitting(true);
    setError(null);
    const runtime = Number(runtimeMinutes);
    try {
      await api.createMovie({
        title: title.trim(),
        originalTitle: originalTitle.trim() || undefined,
        overview: overview.trim() || undefined,
        originalLanguage: originalLanguage.trim().toLowerCase() || 'en',
        genres: genres.trim() || undefined,
        runtimeMinutes: runtimeMinutes && runtime > 0 ? Math.round(runtime) : undefined,
        posterUrl: posterUrl.trim() || undefined,
        director: director.trim() || undefined,
        castSummary: castSummary.trim() || undefined,
        releases: releases.map((r) => ({
          countryCode: r.countryCode.trim().toUpperCase(),
          releaseDate: r.releaseDate,
          releaseType: r.releaseType,
          certification: r.certification.trim() || undefined,
          note: r.note.trim() || undefined,
        })),
      });
      resetForm();
      onCreated();
      onClose();
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Failed to submit movie');
    } finally {
      setSubmitting(false);
    }
  }

  return (
    <div
      className="fixed inset-0 z-50 flex items-center justify-center bg-black/80 p-4 backdrop-blur-sm"
      onClick={onClose}
    >
      <div
        onClick={(e) => e.stopPropagation()}
        className="relative max-h-[90vh] w-full max-w-2xl overflow-y-auto rounded-3xl border border-zinc-800 bg-zinc-950 p-6 shadow-2xl"
      >
        <div className="flex items-start justify-between gap-4 border-b border-zinc-800 pb-4">
          <div>
            <h2 className="font-display text-3xl font-extrabold text-white">Add a film</h2>
            <p className="mt-1 text-sm text-zinc-400">
              Missing a local or independent release? Add it with the date it opens in each country.
            </p>
          </div>
          <button
            type="button"
            onClick={onClose}
            aria-label="Close"
            className="flex h-8 w-8 items-center justify-center rounded-full border border-zinc-800 text-zinc-400 hover:text-white"
          >
            <X className="h-4 w-4" />
          </button>
        </div>

        {error && (
          <div className="mt-4 rounded-xl border border-rose-500/30 bg-rose-500/10 px-3 py-2 text-xs text-rose-300">
            {error}
          </div>
        )}

        <form onSubmit={handleSubmit} className="mt-4 space-y-4">
          <div className="grid gap-3 sm:grid-cols-2">
            <div>
              <label className="mb-1 block text-xs font-medium text-zinc-300">Title *</label>
              <input
                required
                value={title}
                onChange={(e) => setTitle(e.target.value)}
                placeholder="e.g. Cinema Paradiso Revival"
                className="w-full rounded-xl border border-zinc-800 bg-zinc-900 px-3 py-2 text-xs text-zinc-100 focus:border-amber-400 focus:outline-none"
              />
            </div>
            <div>
              <label className="mb-1 block text-xs font-medium text-zinc-300">Original Title</label>
              <input
                value={originalTitle}
                onChange={(e) => setOriginalTitle(e.target.value)}
                placeholder="Native script title (optional)"
                className="w-full rounded-xl border border-zinc-800 bg-zinc-900 px-3 py-2 text-xs text-zinc-100 focus:border-amber-400 focus:outline-none"
              />
            </div>
          </div>

          <div className="grid gap-3 sm:grid-cols-3">
            <div>
              <label className="mb-1 block text-xs font-medium text-zinc-300">
                Language ISO Code *
              </label>
              <input
                required
                maxLength={3}
                pattern="[A-Za-z]{2,3}"
                title="2 or 3 letter ISO 639 language code, e.g. en, hi, yue"
                value={originalLanguage}
                onChange={(e) => setOriginalLanguage(e.target.value)}
                placeholder="en, hi, ta, ja, fr, yo..."
                className="w-full rounded-xl border border-zinc-800 bg-zinc-900 px-3 py-2 text-xs text-zinc-100 focus:border-amber-400 focus:outline-none"
              />
            </div>
            <div>
              <label className="mb-1 block text-xs font-medium text-zinc-300">Genres</label>
              <input
                value={genres}
                onChange={(e) => setGenres(e.target.value)}
                placeholder="Drama, Thriller"
                className="w-full rounded-xl border border-zinc-800 bg-zinc-900 px-3 py-2 text-xs text-zinc-100 focus:border-amber-400 focus:outline-none"
              />
            </div>
            <div>
              <label className="mb-1 block text-xs font-medium text-zinc-300">Runtime (min)</label>
              <input
                type="number"
                min={1}
                max={1000}
                value={runtimeMinutes}
                onChange={(e) => setRuntimeMinutes(e.target.value)}
                className="w-full rounded-xl border border-zinc-800 bg-zinc-900 px-3 py-2 text-xs text-zinc-100 focus:border-amber-400 focus:outline-none"
              />
            </div>
          </div>

          <div className="grid gap-3 sm:grid-cols-2">
            <div>
              <label className="mb-1 block text-xs font-medium text-zinc-300">Director</label>
              <input
                value={director}
                onChange={(e) => setDirector(e.target.value)}
                className="w-full rounded-xl border border-zinc-800 bg-zinc-900 px-3 py-2 text-xs text-zinc-100 focus:border-amber-400 focus:outline-none"
              />
            </div>
            <div>
              <label className="mb-1 block text-xs font-medium text-zinc-300">Cast</label>
              <input
                value={castSummary}
                onChange={(e) => setCastSummary(e.target.value)}
                className="w-full rounded-xl border border-zinc-800 bg-zinc-900 px-3 py-2 text-xs text-zinc-100 focus:border-amber-400 focus:outline-none"
              />
            </div>
          </div>

          <div>
            <label className="mb-1 block text-xs font-medium text-zinc-300">Poster Image URL</label>
            <input
              type="url"
              value={posterUrl}
              onChange={(e) => setPosterUrl(e.target.value)}
              placeholder="https://... (optional)"
              className="w-full rounded-xl border border-zinc-800 bg-zinc-900 px-3 py-2 text-xs text-zinc-100 focus:border-amber-400 focus:outline-none"
            />
          </div>

          <div>
            <label className="mb-1 block text-xs font-medium text-zinc-300">Synopsis</label>
            <textarea
              rows={2}
              value={overview}
              onChange={(e) => setOverview(e.target.value)}
              className="w-full rounded-xl border border-zinc-800 bg-zinc-900 px-3 py-2 text-xs text-zinc-100 focus:border-amber-400 focus:outline-none"
            />
          </div>

          {/* Country Theatrical Dates */}
          <div className="space-y-2 rounded-2xl border border-zinc-800 bg-zinc-900/40 p-4">
            <div className="flex items-center justify-between">
              <span className="text-sm font-semibold text-zinc-200">Where and when it opens</span>
              <button
                type="button"
                onClick={addReleaseRow}
                className="inline-flex items-center gap-1 rounded-lg border border-zinc-700 bg-zinc-800 px-2.5 py-1 text-xs text-zinc-200 hover:bg-zinc-700"
              >
                <Plus className="h-3.5 w-3.5" /> Add Country
              </button>
            </div>

            {releases.map((row, idx) => (
              <div key={idx} className="grid gap-2 sm:grid-cols-12">
                <input
                  required
                  maxLength={2}
                  pattern="[A-Za-z]{2}"
                  title="2-letter ISO country code, e.g. US, IN, NG"
                  aria-label="Country code"
                  value={row.countryCode}
                  onChange={(e) => updateRow(idx, { countryCode: e.target.value.toUpperCase() })}
                  placeholder="ISO (US, IN)"
                  className="sm:col-span-2 rounded-lg border border-zinc-800 bg-zinc-950 px-2.5 py-1.5 font-mono-code text-xs uppercase text-zinc-100"
                />
                <input
                  required
                  type="date"
                  aria-label="Release date"
                  value={row.releaseDate}
                  onChange={(e) => updateRow(idx, { releaseDate: e.target.value })}
                  className="sm:col-span-3 rounded-lg border border-zinc-800 bg-zinc-950 px-2.5 py-1.5 text-xs text-zinc-100 [color-scheme:dark]"
                />
                <select
                  aria-label="Release type"
                  value={row.releaseType}
                  onChange={(e) =>
                    updateRow(idx, { releaseType: e.target.value as ReleaseType })
                  }
                  className="sm:col-span-2 rounded-lg border border-zinc-800 bg-zinc-950 px-2 py-1.5 text-xs text-zinc-100"
                >
                  <option value="THEATRICAL">Wide</option>
                  <option value="THEATRICAL_LIMITED">Limited</option>
                  <option value="PREMIERE">Premiere</option>
                  <option value="FESTIVAL">Festival</option>
                  <option value="RE_RELEASE">Re-release</option>
                </select>
                <input
                  aria-label="Certification"
                  maxLength={30}
                  value={row.certification}
                  onChange={(e) => updateRow(idx, { certification: e.target.value })}
                  placeholder="Rating"
                  className="sm:col-span-2 rounded-lg border border-zinc-800 bg-zinc-950 px-2.5 py-1.5 text-xs text-zinc-100"
                />
                <input
                  aria-label="Note"
                  maxLength={250}
                  value={row.note}
                  onChange={(e) => updateRow(idx, { note: e.target.value })}
                  placeholder="Note / cities"
                  className="sm:col-span-2 rounded-lg border border-zinc-800 bg-zinc-950 px-2.5 py-1.5 text-xs text-zinc-100"
                />
                <button
                  type="button"
                  aria-label="Remove country"
                  disabled={releases.length === 1}
                  onClick={() => removeRow(idx)}
                  className="sm:col-span-1 flex items-center justify-center rounded-lg border border-zinc-800 text-zinc-400 hover:text-rose-400 disabled:opacity-30"
                >
                  <Trash2 className="h-3.5 w-3.5" />
                </button>
              </div>
            ))}
          </div>

          <div className="flex justify-end gap-2 pt-2">
            <button
              type="button"
              onClick={onClose}
              className="rounded-xl border border-zinc-800 px-4 py-2 text-xs text-zinc-300 hover:bg-zinc-900"
            >
              Cancel
            </button>
            <button
              type="submit"
              disabled={submitting}
              className="rounded-xl bg-amber-400 px-5 py-2 text-xs font-semibold text-zinc-950 hover:bg-amber-300 disabled:opacity-50"
            >
              {submitting ? 'Adding...' : 'Add film'}
            </button>
          </div>
        </form>
      </div>
    </div>
  );
}
