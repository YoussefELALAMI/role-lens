interface JobBoxProps {
  text: string;
  onChange: (text: string) => void;
  onRead: () => void;
  /** Why the last text was not read, and what to do about it. */
  error: string | null;
  /** True when the user has just asked for the box, or was sent back to it. */
  autoFocus: boolean;
}

/** Where a job ad is pasted: the text, what will come out of it, and the button, in one frame. */
export default function JobBox({ text, onChange, onRead, error, autoFocus }: JobBoxProps) {
  return (
    <section aria-labelledby="job-title">
      <h2 id="job-title" className="step">
        The job ad
      </h2>
      <div className="box">
        <textarea
          value={text}
          onChange={(event) => onChange(event.target.value)}
          placeholder="Paste the job ad here"
          aria-label="Job ad"
          aria-describedby="job-hint"
          aria-invalid={error !== null}
          autoFocus={autoFocus}
        />
        <div className="box-foot">
          {error ? (
            <p key="error" id="job-hint" className="error" role="alert">
              {error}
            </p>
          ) : (
            <p id="job-hint">You'll see what it requires, what is only a plus, and what it doesn't say.</p>
          )}
          <button type="button" className="btn btn-main" onClick={onRead} disabled={!text.trim()}>
            Read this ad
          </button>
        </div>
      </div>
    </section>
  );
}
