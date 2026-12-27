/**
 * Mirrors com.rolelens.api.job.* on the backend:
 *   - MatchStatus   -> job/enums/MatchStatus.java
 *   - KnockoutRule  -> job/enums/KnockoutRule.java
 *   - MatchResult   -> job/dto/MatchResult.java
 *   - MatchDetails  -> job/dto/MatchDetails.java
 * Endpoint: job/controller/MatchController.java (/api/postings/{id}/match)
 */
import { httpClient } from "./httpClient";
import type { Requirement } from "./postings";

/** A requirement that is a knock_out, or left to_check, is out of the score. */
export type MatchStatus = "covered" | "partial" | "missing" | "knock_out" | "to_check";

export type KnockoutRule = "years" | "languages" | "location" | "authorization";

export interface MatchedRequirement extends Requirement {
  status: MatchStatus;
  /** What it counts for in the score. */
  weight: number | null;
  /** The line of the CV that shows it, null when there is none. */
  cvQuote: string | null;
  /** One sentence: why it has this status. */
  reason: string;
}

export interface MatchResult {
  /** The must-haves, then the nice-to-haves, in the order of the ad. */
  requirements: MatchedRequirement[];
  /** Except for the place of the job, each one repeats a requirement. ok is null when the user has to check it. */
  knockouts: { rule: KnockoutRule; ok: boolean | null; note: string }[];
  /** From 0 to 100, null when nothing can be scored. */
  fitScore: number | null;
}

export interface MatchDetails {
  id: string;
  postingId: string;
  cvId: string;
  createdAt: string;
  match: MatchResult;
}

/** Compares a saved ad with the last CV uploaded. The same comparison gives the same report. */
export function matchPosting(postingId: string): Promise<MatchDetails> {
  return httpClient.post<MatchDetails>(`/postings/${postingId}/match`);
}
