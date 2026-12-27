import { useMemo, useRef } from "react";
import type { CvProfile } from "../api/cvService";
import { useFocusWhenFree } from "../focus";
import { count, skillsLabel } from "../labels";
import { linesWith, markCv } from "../marks";
import MarkedText from "./MarkedText";

interface CvPanelProps {
  rawText: string;
  /** null when the model gave no profile (no key, timeout, invalid answer). */
  profile: CvProfile | null;
  /** What the report asked to show, or null. A new object asks again, even with the same words. */
  proof?: { quote: string } | null;
}

/** The text of the CV as a machine gets it, with its skills marked. */
export default function CvPanel({ rawText, profile, proof = null }: CvPanelProps) {
  const marked = useMemo(() => markCv(rawText, profile?.skills ?? []), [rawText, profile]);
  const chosenLines = useMemo(() => (proof ? linesWith(proof.quote, rawText) : undefined), [proof, rawText]);
  const wordCount = rawText.split(/\s+/).filter(Boolean).length;
  const startRef = useRef<HTMLParagraphElement>(null);
  useFocusWhenFree(startRef);

  return (
    <MarkedText {...marked} summary={skillsLabel(profile)} chosenLines={chosenLines}>
      <p ref={startRef} tabIndex={-1} className="remark">
        What an ATS sees: the plain text of your PDF, {count(marked.lines.length, "line")} and{" "}
        {count(wordCount, "word")}. If something is missing or scrambled here, an ATS will probably miss it too.
      </p>
    </MarkedText>
  );
}
