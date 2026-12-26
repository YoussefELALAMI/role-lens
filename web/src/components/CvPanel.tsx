import { useMemo, useRef } from "react";
import type { CvProfile } from "../api/cvService";
import { useFocusWhenFree } from "../focus";
import { markCv } from "../marks";
import MarkedText from "./MarkedText";

interface CvPanelProps {
  rawText: string;
  /** null when the model gave no profile (no key, timeout, invalid answer). */
  profile: CvProfile | null;
}

/** The text of the CV as a machine gets it, with the words that show each skill. */
export default function CvPanel({ rawText, profile }: CvPanelProps) {
  const marked = useMemo(() => markCv(rawText, profile?.skills ?? []), [rawText, profile]);
  const wordCount = rawText.split(/\s+/).filter(Boolean).length;
  const startRef = useRef<HTMLParagraphElement>(null);
  useFocusWhenFree(startRef);

  return (
    <MarkedText {...marked} summary={summaryOf(profile)}>
      <p ref={startRef} tabIndex={-1} className="remark">
        What an ATS sees: the plain text of your PDF, {count(marked.lines.length, "line")} and{" "}
        {count(wordCount, "word")}. If something is missing or scrambled here, an ATS will probably miss it too.
      </p>
    </MarkedText>
  );
}

function summaryOf(profile: CvProfile | null): string {
  if (profile === null) return "The skills could not be read this time. Upload the CV again to retry.";
  if (profile.skills.length === 0) return "No skill with a line of your CV to back it.";
  return `${count(profile.skills.length, "skill")} found`;
}

function count(n: number, noun: string): string {
  return `${n} ${noun}${n === 1 ? "" : "s"}`;
}
