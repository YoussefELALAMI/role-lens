import { useMemo, useRef, type ReactNode } from "react";
import type { ExtractedPosting, PostingDetails, RemotePolicy } from "../api/postings";
import { useFocusWhenFree } from "../focus";
import { markAd } from "../marks";
import MarkedText from "./MarkedText";
import NotStated from "./NotStated";

interface PostingPanelProps {
  /** The ad as it was pasted. */
  text: string;
  /** What was read in it. null while it is being read. */
  details: PostingDetails | null;
  /** The buttons that show the report in the place of the text, when there can be one. */
  choice?: ReactNode;
  /** The report, shown in the place of the text. */
  report?: ReactNode;
}

const REMOTE_LABELS: Record<RemotePolicy, string> = {
  onsite: "on site",
  hybrid: "some days remote",
  remote: "fully remote",
};

/** The job ad, with what it requires, what is only a plus, and what it doesn't say. */
export default function PostingPanel({ text, details, choice, report }: PostingPanelProps) {
  const posting = details?.posting ?? null;
  const marked = useMemo(() => markAd(text, posting), [text, posting]);
  const titleRef = useRef<HTMLHeadingElement>(null);
  useFocusWhenFree(titleRef);

  const facts = posting ? factsOf(posting) : [];
  const stated = facts.flatMap(({ value }) => value ?? []);
  const missing = facts.filter(({ value }) => value === null).map(({ name }) => name);

  return (
    <article className={details ? undefined : "is-working"} aria-labelledby="posting-title">
      <header className="row">
        <div className="document-head">
          <h2
            id="posting-title"
            ref={titleRef}
            tabIndex={-1}
            className={details ? "is-quoted" : undefined}
            lang={posting?.language ?? undefined}
          >
            {details ? (details.title ?? "(untitled)") : "Reading the job ad…"}
          </h2>
          {stated.length > 0 && (
            <ul className="facts">
              {stated.map((fact) => (
                <li key={fact}>{fact}</li>
              ))}
            </ul>
          )}
        </div>
        {missing.length > 0 && (
          <div className="notes">
            <NotStated facts={missing} />
          </div>
        )}
      </header>

      {choice}
      {report}
      {/* The text stays there behind the report, with what was selected in it. */}
      <div hidden={Boolean(report)}>
        <MarkedText
          {...marked}
          summary={
            posting ? summaryOf(posting) : "Looking for what it requires. This usually takes a few seconds."
          }
          language={posting?.language}
        >
          {posting && <p className="remark">Personality traits are not marked, because a CV can't show them.</p>}
        </MarkedText>
      </div>
    </article>
  );
}

/** Each fact in the words to show. Its value is null when the ad doesn't give it. */
function factsOf({ company, location, remote, yearsRequired, languagesRequired }: ExtractedPosting) {
  return [
    { name: "company", value: company },
    { name: "place", value: location },
    { name: "remote work", value: remote && REMOTE_LABELS[remote] },
    { name: "years of experience", value: yearsLabel(yearsRequired) },
    // "Required", because the ad can still count a language as a plus.
    {
      name: "required language",
      value: languagesRequired.length > 0 ? `${languagesRequired.join(" and ")} required` : null,
    },
  ];
}

function yearsLabel(years: number | null): string | null {
  if (years === null) return null;
  if (years === 0) return "no experience needed";
  return `${years} ${years === 1 ? "year" : "years"} of experience or more`;
}

function summaryOf({ mustHaves, niceToHaves }: ExtractedPosting): string {
  if (mustHaves.length + niceToHaves.length === 0) return "It asks for nothing that a CV can show.";
  const required = mustHaves.length > 0 ? `${mustHaves.length} required` : "Nothing required";
  const plus = niceToHaves.length > 0 ? `${niceToHaves.length} only a plus` : "nothing marked as a plus";
  return `${required}, ${plus}`;
}
