import { useEffect, useRef, useState, type ReactNode } from "react";
import type { Line, MarkedDocument, Note } from "../marks";

interface MarkedTextProps extends MarkedDocument {
  /** What was found, or what is being looked for. */
  summary?: string;
  /** The language of the text when it is known, so that a screen reader pronounces it right. */
  language?: string | null;
  /** The numbers of the lines to bring on screen and pick out. A new list does it again. */
  chosenLines?: number[];
  /** What to know before reading the text. */
  children?: ReactNode;
}

const NO_LINES: number[] = [];

/** A text as a careful reader leaves it: the words that matter are marked, and the margin says why. */
export default function MarkedText({
  lines,
  unplaced,
  summary,
  language,
  chosenLines = NO_LINES,
  children,
}: MarkedTextProps) {
  /** The last note that was picked out here, or null to let go, and the lines that were chosen before that. */
  const [picked, setPicked] = useState<{ noteId: string | null; after: number[] }>({ noteId: null, after: NO_LINES });
  const [onlyMarked, setOnlyMarked] = useState(false);
  // The marks are drawn once, when they appear, and not again each time the text is shown.
  const [isDrawn, setIsDrawn] = useState(false);

  // One thing at a time is picked out, and the last choice wins: a note here, or lines from the report.
  const isPickedLast = picked.after === chosenLines;
  const selectedId = isPickedLast ? picked.noteId : null;
  const selectedLines = isPickedLast ? NO_LINES : chosenLines;
  const hasSelection = selectedId !== null || selectedLines.length > 0;

  useEffect(() => {
    if (!hasSelection) return;

    function handleKey(event: KeyboardEvent) {
      if (event.key === "Escape") setPicked({ noteId: null, after: chosenLines });
    }

    window.addEventListener("keydown", handleKey);
    return () => window.removeEventListener("keydown", handleKey);
  }, [hasSelection, chosenLines]);

  const chosenRef = useRef<HTMLDivElement>(null);
  useEffect(() => {
    const line = chosenRef.current;
    if (!line) return;
    line.scrollIntoView({ block: "center" });
    // On a small screen this text has just taken the place of the report, and of the button that was clicked.
    const focused = document.activeElement;
    const isFree = !focused || focused === document.body || focused.getClientRects().length === 0;
    if (isFree) line.focus({ preventScroll: true });
  }, [chosenLines]);

  function select({ id }: Note) {
    setPicked({ noteId: id === selectedId ? null : id, after: chosenLines });
  }

  function noteButton(note: Note) {
    return (
      <button
        key={note.id}
        type="button"
        className={`note is-${note.kind}`}
        aria-pressed={note.id === selectedId}
        onClick={() => select(note)}
      >
        <NoteText {...note} />
      </button>
    );
  }

  function row(line: Line) {
    const isChosen = selectedLines.includes(line.number);
    return (
      <div
        key={line.number}
        ref={line.number === selectedLines[0] ? chosenRef : undefined}
        className={isChosen ? "row is-chosen" : "row"}
        tabIndex={isChosen ? -1 : undefined}
      >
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
        {line.notes.length > 0 && <div className="notes">{line.notes.map(noteButton)}</div>}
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

      {lines.filter((line) => !onlyMarked || isMarked(line) || selectedLines.includes(line.number)).map(row)}

      {unplaced.length > 0 && (
        <>
          <p className="remark">Also found, but not in one piece in the text:</p>
          {unplaced.map(({ parts, notes }, index) => row({ number: -index - 1, parts, notes }))}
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
