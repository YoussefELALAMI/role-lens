import { useRef, useState, type KeyboardEvent } from "react";
import type { PostingResponse } from "../api/postings";
import { openErrorFor } from "../messages";
import { isOnline } from "../online";

interface SavedAdsProps {
  /** null until the list has been loaded once. */
  postings: PostingResponse[] | null;
  hasFailed: boolean;
  onRetry: () => void;
  /** The ad on screen, if it is one of these. */
  openId: string | null;
  /** Both fail when the API does. */
  onOpen: (id: string) => Promise<void>;
  onDelete: (id: string) => Promise<void>;
}

/** The ads that were read before. Each one can be opened again, or deleted. */
export default function SavedAds({ postings, hasFailed, onRetry, openId, onOpen, onDelete }: SavedAdsProps) {
  const titleRef = useRef<HTMLHeadingElement>(null);
  /** The last ad whose trash can was clicked, and whether the question is still there. */
  const [asked, setAsked] = useState<{ id: string; isOpen: boolean } | null>(null);
  /** The ad that is being opened or deleted right now. */
  const [busyId, setBusyId] = useState<string | null>(null);
  const [error, setError] = useState<{ id: string; text: string } | null>(null);

  async function run(id: string, action: (id: string) => Promise<void>, errorFor: (failure: unknown) => string) {
    setBusyId(id);
    setError(null);
    try {
      await action(id);
      return true;
    } catch (failure) {
      setError({ id, text: errorFor(failure) });
      return false;
    } finally {
      setBusyId(null);
    }
  }

  async function handleDelete(id: string) {
    const isDone = await run(id, onDelete, () => "This ad could not be deleted. Try again in a moment.");
    // The keyboard goes back to the trash can, or to the list when the row is gone.
    setAsked({ id, isOpen: false });
    if (isDone) titleRef.current?.focus();
  }

  function row({ id, title, company, createdAt }: PostingResponse) {
    const name = title ?? "(untitled)";
    const isDeleting = id === asked?.id && asked.isOpen;

    function handleKey(event: KeyboardEvent) {
      if (event.key === "Escape") setAsked({ id, isOpen: false });
    }

    return (
      <li key={id} aria-busy={id === busyId}>
        <button
          type="button"
          className="saved-title"
          aria-current={id === openId ? "true" : undefined}
          disabled={isDeleting}
          onClick={() => void run(id, onOpen, openErrorFor)}
        >
          <span>{name}</span>
        </button>
        {isDeleting ? (
          <div className="saved-question" role="group" aria-label={`Delete ${name}?`} onKeyDown={handleKey}>
            <p>Delete this ad and its report for good?</p>
            <button type="button" className="btn" autoFocus onClick={() => setAsked({ id, isOpen: false })}>
              Keep it
            </button>
            <button
              type="button"
              className="btn btn-delete"
              disabled={id === busyId}
              onClick={() => void handleDelete(id)}
            >
              Delete
            </button>
          </div>
        ) : (
          <>
            <button
              type="button"
              className="btn-icon"
              aria-label={`Delete ${name}`}
              title="Delete"
              autoFocus={id === asked?.id}
              onClick={() => {
                setError(null);
                setAsked({ id, isOpen: true });
              }}
            >
              <svg viewBox="0 0 20 20" aria-hidden="true">
                <path d="M3.5 5.5h13M8 5.5v-2h4v2M5.3 5.5l.8 11h7.8l.8-11M8.4 8.5v5M11.6 8.5v5" />
              </svg>
            </button>
            <ul className="facts">
              {company && <li>{company}</li>}
              <li>
                <time dateTime={createdAt}>{formatDate(createdAt)}</time>
              </li>
              {id === openId && <li>open now</li>}
              {id === busyId && <li className="is-late">opening…</li>}
            </ul>
          </>
        )}
        {error?.id === id && (
          <p className="error" role="alert">
            {error.text}
          </p>
        )}
      </li>
    );
  }

  return (
    <section id="saved" aria-labelledby="saved-title">
      <h2 id="saved-title" ref={titleRef} tabIndex={-1} className="list-title">
        Saved job ads {postings && postings.length > 0 && <span>{postings.length}</span>}
      </h2>

      {hasFailed && (
        <div className="failed">
          <p className="error" role="alert">
            Could not load saved ads.
          </p>
          <button type="button" className="btn" onClick={onRetry}>
            Try again
          </button>
        </div>
      )}

      {postings === null && !hasFailed && <p className="is-late">Loading saved ads…</p>}

      {postings?.length === 0 && (
        <p>Nothing saved yet. Every ad you read is kept here{isOnline() && " for a day"}.</p>
      )}

      {postings && postings.length > 0 && <ul className="saved-list">{postings.map(row)}</ul>}
    </section>
  );
}

/** "5 Nov 2026": clear everywhere, unlike 05/11/2026. */
function formatDate(iso: string): string {
  return new Date(iso).toLocaleDateString("en-GB", { day: "numeric", month: "short", year: "numeric" });
}
