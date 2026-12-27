import { useEffect, useState } from "react";
import type { CvDetails } from "./api/cvService";
import { matchPosting, type MatchResult } from "./api/matches";
import type { PostingDetails } from "./api/postings";
import { CV_REPLACED, matchErrorFor } from "./messages";

/** What was compared, and what came out of it. */
interface Outcome {
  ad: PostingDetails;
  cv: CvDetails;
  attempt: number;
  match: MatchResult | null;
  error: string | null;
}

/** Compares the ad with the CV as soon as there are both, and again when one of them changes. */
export function useMatch(ad: PostingDetails | null, cv: CvDetails | null) {
  const [attempt, setAttempt] = useState(0);
  const [outcome, setOutcome] = useState<Outcome | null>(null);

  useEffect(() => {
    if (!ad || !cv) return;
    let isStale = false;

    matchPosting(ad.id).then(
      ({ cvId, match }) => {
        if (isStale) return;
        // The API compares with the last CV uploaded, which can come from another window.
        const isThisCv = cvId === cv.id;
        setOutcome({ ad, cv, attempt, match: isThisCv ? match : null, error: isThisCv ? null : CV_REPLACED });
      },
      (failure: unknown) => {
        if (!isStale) setOutcome({ ad, cv, attempt, match: null, error: matchErrorFor(failure) });
      },
    );

    return () => {
      isStale = true;
    };
    // The objects, not their ids: the same PDF uploaded again keeps its id, but not always its text.
  }, [ad, cv, attempt]);

  // An answer for another ad or another CV says nothing about these two.
  const isCurrent = outcome !== null && outcome.ad === ad && outcome.cv === cv && outcome.attempt === attempt;
  return {
    /** null while the comparison runs, and when it failed. */
    match: isCurrent ? outcome.match : null,
    error: isCurrent ? outcome.error : null,
    retry: () => setAttempt((last) => last + 1),
  };
}
