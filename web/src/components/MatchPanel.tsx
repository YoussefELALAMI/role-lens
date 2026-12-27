import type { ReactNode } from "react";
import type { MatchedRequirement, MatchResult, MatchStatus } from "../api/matches";
import { says } from "../marks";

interface MatchPanelProps {
  /** null while the ad is being compared with the CV, and when that failed. */
  match: MatchResult | null;
  /** Why there is no report, and what to do about it. */
  error: string | null;
  onRetry: () => void;
  /** True while another CV is being read: the report has to wait for it. */
  isReadingCv: boolean;
  /** The language of the ad, whose words are quoted here. */
  language: string | null;
  /** Shows a line in the CV. */
  onShowQuote: (quote: string) => void;
}

const STATUS_LABELS: Record<MatchStatus, string> = {
  knock_out: "Not met",
  missing: "Missing",
  partial: "Partly covered",
  covered: "Covered",
  to_check: "Check yourself",
};

/** What the ad requires, the problems first. */
const MUST_HAVE_GROUPS = ["knock_out", "missing", "partial", "covered"] as const;

/** The report: what the CV shows of the ad, starting with what it doesn't show. */
export default function MatchPanel({ match, error, onRetry, isReadingCv, language, onShowQuote }: MatchPanelProps) {
  const isWaiting = isReadingCv || (!match && !error);
  const report = isWaiting ? null : match;

  return (
    <section aria-label="Match report" className={isWaiting ? "is-working is-late" : undefined}>
      <div className="row verdict">
        {/* Always there, so that a screen reader says what comes into it. */}
        <div role="status">
          {isWaiting && (
            <p>
              {isReadingCv
                ? "Reading your CV first. The report comes right after."
                : "Comparing the ad with your CV. This usually takes a few seconds."}
            </p>
          )}
          {report && <Verdict {...report} />}
        </div>
        {report && report.fitScore !== null && (
          <div className="notes">
            <p className="note">
              The score is how much of this ad your CV shows. It says nothing about your chances of being hired.
            </p>
          </div>
        )}
      </div>

      {!isWaiting && error && (
        <div className="failed">
          <p className="error" role="alert">
            {error}
          </p>
          <button type="button" className="btn" onClick={onRetry}>
            Try again
          </button>
        </div>
      )}

      {report && <Requirements match={report} language={language} onShowQuote={onShowQuote} />}
    </section>
  );
}

/** The answer in ten seconds. Facts only: whether the job is worth it is for the user to say. */
function Verdict({ requirements, fitScore }: MatchResult) {
  const mustHaves = requirements.filter((requirement) => !isPlus(requirement));
  const [notMet, missing, partial, toCheck] = (["knock_out", "missing", "partial", "to_check"] as const).map(
    (status) => withStatus(mustHaves, status).length,
  );

  const facts: string[] = [];
  if (mustHaves.length === 0) facts.push("This ad requires nothing that a CV can show.");
  if (missing > 0) facts.push(`${missing} ${missing === 1 ? "must-have is" : "must-haves are"} missing.`);
  else if (mustHaves.length > 0 && notMet === 0) {
    facts.push(partial + toCheck > 0 ? "No must-have is missing." : "Every must-have is covered.");
  }
  if (partial > 0) facts.push(`${partial} ${partial === 1 ? "is" : "are"} only partly covered.`);
  if (toCheck > 0) facts.push(`${toCheck} ${toCheck === 1 ? "is" : "are"} for you to check.`);
  if (notMet > 0 && fitScore !== null) {
    facts.push(`Without ${notMet === 1 ? "it" : "them"}, your CV scores ${fitScore} of 100.`);
  }

  return (
    <>
      {/* A hard condition that is not met weighs more than any score. */}
      {notMet > 0 ? (
        <p className="not-met">
          {notMet} {notMet === 1 ? "condition is" : "conditions are"} not met
        </p>
      ) : (
        fitScore !== null && (
          <p className="score">
            <b>{fitScore}</b> of 100
          </p>
        )
      )}
      <p>{facts.join(" ")}</p>
    </>
  );
}

/** Each thing the ad asks for, with the line of the CV that shows it. Why it is there is in the margin. */
function Requirements({
  match: { requirements, knockouts, fitScore },
  language,
  onShowQuote,
}: Pick<MatchPanelProps, "language" | "onShowQuote"> & { match: MatchResult }) {
  const mustHaves = requirements.filter((requirement) => !isPlus(requirement));
  // The other knock-outs repeat a requirement.
  const location = knockouts.find(({ rule }) => rule === "location");

  function item(requirement: MatchedRequirement) {
    const { id, text, status, cvQuote, reason } = requirement;
    // When the line of the CV has the very words of the ad, there is nothing to explain.
    const isObvious = status === "covered" && cvQuote !== null && says(cvQuote, text);
    return (
      <li key={id} className="row">
        <div>
          <p className="wanted" lang={language ?? undefined}>
            {text}
          </p>
          {cvQuote && (
            <button type="button" className="quote" onClick={() => onShowQuote(cvQuote)}>
              <span className="visually-hidden">Show in your CV:</span> {cvQuote}
            </button>
          )}
        </div>
        {(isPlus(requirement) || !isObvious) && (
          <div className="notes">
            <p className="note">
              {isPlus(requirement) && <b>{STATUS_LABELS[status]}. </b>}
              {!isObvious && reason}
            </p>
          </div>
        )}
      </li>
    );
  }

  return (
    <>
      {MUST_HAVE_GROUPS.map((status) => (
        <Group key={status} title={STATUS_LABELS[status]} items={withStatus(mustHaves, status).map(item)} />
      ))}
      <Group title="A plus" items={requirements.filter(isPlus).map(item)} />
      <Group
        title={STATUS_LABELS.to_check}
        items={[
          ...withStatus(mustHaves, "to_check").map(item),
          ...(location
            ? [
                <li key="location" className="row">
                  <p>{location.note}</p>
                </li>,
              ]
            : []),
        ]}
      />

      {fitScore !== null && (
        <p className="remark">
          How the score is counted: experience, qualifications and languages count for 2, technologies and knowledge
          for 1.5, and each plus for 1. What is only partly covered counts for half, and what you have to check
          doesn't count.
        </p>
      )}
    </>
  );
}

function Group({ title, items }: { title: string; items: ReactNode[] }) {
  if (items.length === 0) return null;
  return (
    <section>
      <h3 className="list-title">
        {title} <span>{items.length}</span>
      </h3>
      <ul className="requirements">{items}</ul>
    </section>
  );
}

function isPlus({ id }: MatchedRequirement): boolean {
  return id.startsWith("N");
}

function withStatus(requirements: MatchedRequirement[], status: MatchStatus): MatchedRequirement[] {
  return requirements.filter((requirement) => requirement.status === status);
}
