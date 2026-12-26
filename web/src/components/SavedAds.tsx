import type { PostingResponse } from "../api/postings";

interface SavedAdsProps {
  /** null until the list has been loaded once. */
  postings: PostingResponse[] | null;
  hasFailed: boolean;
  onRetry: () => void;
}

export default function SavedAds({ postings, hasFailed, onRetry }: SavedAdsProps) {
  return (
    <section id="saved" aria-labelledby="saved-title">
      <h2 id="saved-title" className="list-title">
        Saved job ads {postings && postings.length > 0 && <span>{postings.length}</span>}
      </h2>

      {hasFailed && (
        <div className="saved-failed">
          <p className="error" role="alert">
            Could not load saved ads.
          </p>
          <button type="button" className="btn" onClick={onRetry}>
            Try again
          </button>
        </div>
      )}

      {postings === null && !hasFailed && <p className="is-late">Loading saved ads…</p>}

      {postings?.length === 0 && <p>Nothing saved yet. Every ad you read is kept here.</p>}

      {postings && postings.length > 0 && (
        <ul className="saved-list">
          {postings.map((posting) => (
            <li key={posting.id}>
              <span className="saved-title">{posting.title ?? "(untitled)"}</span>
              <time dateTime={posting.createdAt}>{formatDate(posting.createdAt)}</time>
              {posting.company && <span className="saved-company">{posting.company}</span>}
            </li>
          ))}
        </ul>
      )}
    </section>
  );
}

/** "5 Nov 2026": clear everywhere, unlike 05/11/2026. */
function formatDate(iso: string): string {
  return new Date(iso).toLocaleDateString("en-GB", { day: "numeric", month: "short", year: "numeric" });
}
