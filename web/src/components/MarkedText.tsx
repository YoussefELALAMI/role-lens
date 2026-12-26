import { useEffect, useState, type ReactNode } from "react";
import type { Line, MarkedDocument, Note } from "../marks";

interface MarkedTextProps extends MarkedDocument {
  /** What was found, or what is being looked for. */
  summary?: string;
  /** The language of the text when it is known, so that a screen reader pronounces it right. */
  language?: string | null;
  /** What to know before reading the text. */
  children?: ReactNode;
}

/** A text as a careful reader leaves it: the words that matter are marked, and the margin says why. */
export default function MarkedText({ lines, unplaced, summary, language, children }: MarkedTextProps) {
  /** The note that is picked out, with its marks. */
  const [selectedId, setSelectedId] = useState<string | null>(null);
  const [onlyMarked, setOnlyMarked] = useState(false);
  // The marks are drawn once, when they appear, and not again each time the text is shown.
  const [isDrawn, setIsDrawn] = useState(false);

  useEffect(() => {
    if (selectedId === null) return;

    function handleKey(event: KeyboardEvent) {
      if (event.key === "Escape") setSelectedId(null);
    }

    window.addEventListener("keydown", handleKey);
    return () => window.removeEventListener("keydown", handleKey);
  }, [selectedId]);

  function select({ id }: Note) {
    setSelectedId(id === selectedId ? null : id);
  }

  function row(line: Line) {
    return (
      <div key={line.number} className="row">
        <p className="line" lang={language ?? undefined}>
          {line.parts.map(({ text, note }, index) =>
            note ? (
              // Clicking a mark is for the mouse. The keyboard gets the same from the note, a real button.
              <mark
                key={index}
                className={`is-${note.kind}${note.id === selectedId ? " is-selected" : ""}`}
                onClick={() => select(note)}
              >
                {text}
              </mark>
            ) : (
              text
            ),
          )}
        </p>
        {line.notes.length > 0 && (
          <div className="notes">
            {line.notes.map((note) => (
              <button
                key={note.id}
                type="button"
                className={`note is-${note.kind}`}
                aria-pressed={note.id === selectedId}
                onClick={() => select(note)}
              >
                <NoteText {...note} />
              </button>
            ))}
          </div>
        )}
      </div>
    );
  }

  return (
    <div className={isDrawn ? undefined : "is-drawing"} onAnimationEnd={() => setIsDrawn(true)}>
      {summary && (
        <div className="summary">
          <p role="status">{summary}</p>
          {lines.some(isMarked) && (
            <label>
              <input type="checkbox" checked={onlyMarked} onChange={(event) => setOnlyMarked(event.target.checked)} />
              Show only marked lines
            </label>
          )}
        </div>
      )}
      {children}

      {lines.filter((line) => !onlyMarked || isMarked(line)).map(row)}

      {unplaced.length > 0 && (
        <>
          <p className="remark">Also found, but not in one piece in the text:</p>
          {unplaced.map(row)}
        </>
      )}
    </div>
  );
}

function isMarked(line: Line): boolean {
  return line.parts.some((part) => part.note);
}

function NoteText({ kind, labels }: Note) {
  const text = labels.join(", ");
  if (kind === "skill") return <b>{text}</b>;
  return (
    <>
      <b>{kind === "required" ? "Required" : "A plus"}</b> {text}
    </>
  );
}
