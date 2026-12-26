import type { ExtractedPosting, RemotePolicy, Requirement } from "../api/postings";

interface PostingPanelProps {
  title: string | null;
  company: string | null;
  /** null when the model gave no reading (no key, timeout, invalid answer). */
  posting: ExtractedPosting | null;
}

const REMOTE_LABELS: Record<RemotePolicy, string> = {
  onsite: "On site",
  hybrid: "Some days remote",
  remote: "Fully remote",
};

export default function PostingPanel({ title, company, posting }: PostingPanelProps) {
  return (
    <section className="asks" aria-labelledby="asks-title">
      <header className="asks-head">
        <h2 id="asks-title">What this ad asks for</h2>
        <p className="asks-sub">{[title, company].filter(Boolean).join(" · ")}</p>
      </header>

      {posting === null ? (
        <p className="empty">The ad is saved, but it could not be read this time. Save it again to retry.</p>
      ) : (
        <>
          <dl className="asks-facts">
            <Fact label="Place" value={posting.location} whenMissing="Not found in the ad" />
            <Fact
              label="Remote work"
              value={posting.remote && REMOTE_LABELS[posting.remote]}
              whenMissing="Not found in the ad"
            />
            <Fact
              label="Years of experience"
              value={yearsLabel(posting.yearsRequired)}
              whenMissing="No number given"
            />
            <Fact
              label="Required languages"
              value={posting.languagesRequired.join(", ")}
              whenMissing="None named"
            />
          </dl>

          <div className="asks-lists">
            <RequirementList
              title="Required"
              requirements={posting.mustHaves}
              whenEmpty="Nothing that a CV can show."
              language={posting.language}
            />
            <RequirementList
              title="A plus"
              requirements={posting.niceToHaves}
              whenEmpty="Nothing marked as a plus."
              language={posting.language}
            />
          </div>

          <p className="asks-note">
            In the ad's own words. Personality traits are left out, because a CV can't show them.
          </p>
        </>
      )}
    </section>
  );
}

function yearsLabel(years: number | null): string | null {
  if (years === null) return null;
  if (years === 0) return "None needed";
  return `${years} or more`;
}

interface FactProps {
  label: string;
  value: string | null;
  /** Only what is sure: the ad can ask for "solid experience" without giving a number. */
  whenMissing: string;
}

function Fact({ label, value, whenMissing }: FactProps) {
  return (
    <div>
      <dt>{label}</dt>
      {value ? <dd>{value}</dd> : <dd className="is-missing">{whenMissing}</dd>}
    </div>
  );
}

interface RequirementListProps {
  title: string;
  requirements: Requirement[];
  whenEmpty: string;
  /** The requirements are quoted from the ad, so they keep its language for screen readers. */
  language: string | null;
}

function RequirementList({ title, requirements, whenEmpty, language }: RequirementListProps) {
  return (
    <div>
      <h3>{title}</h3>
      {requirements.length === 0 ? (
        <p className="empty">{whenEmpty}</p>
      ) : (
        <ul className="asks-list" aria-label={title} lang={language ?? undefined}>
          {requirements.map((requirement) => (
            <li key={requirement.id}>{requirement.text}</li>
          ))}
        </ul>
      )}
    </div>
  );
}
