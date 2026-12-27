/**
 * Mirrors com.rolelens.api.job.* on the backend:
 *   - Source           -> job/enums/Source.java
 *   - CreatePostingRequest -> job/dto/CreatePostingRequest.java
 *   - PostingResponse  -> job/dto/PostingResponse.java
 *   - PostingDetails   -> job/dto/PostingDetails.java
 *   - ExtractedPosting -> job/dto/ExtractedPosting.java
 * Endpoints: job/controller/JobPostingController.java (/api/postings)
 */
import { httpClient } from "./httpClient";

export type Source = "PAGE" | "PASTE" | "GREENHOUSE" | "LEVER";

export interface CreatePostingRequest {
  source: Source;
  url?: string;
  text: string;
}

export interface PostingResponse {
  id: string;
  title: string | null;
  company: string | null;
  createdAt: string;
}

/** Matches the limit enforced by the backend (JobPostingService.MAX_TEXT_LENGTH). */
export const MAX_AD_LENGTH = 30_000;

export type RemotePolicy = "onsite" | "hybrid" | "remote";

export type RequirementType =
  | "technology"
  | "knowledge"
  | "experience"
  | "degree"
  | "language"
  | "authorization";

/** id is R1, R2... for a must-have and N1, N2... for a nice-to-have. */
export interface Requirement {
  id: string;
  type: RequirementType;
  text: string;
}

/** What the ad asks for. A field is null when the ad doesn't say. */
export interface ExtractedPosting {
  title: string | null;
  company: string | null;
  /** The language the ad is written in: "en", "fr". */
  language: string | null;
  location: string | null;
  remote: RemotePolicy | null;
  mustHaves: Requirement[];
  niceToHaves: Requirement[];
  yearsRequired: number | null;
  languagesRequired: string[];
}

export interface PostingDetails extends PostingResponse {
  /** The ad as it was saved. */
  text: string;
  /** null when the ad was not read, or not by this version of RoleLens. Saving the same text again retries. */
  posting: ExtractedPosting | null;
}

const RESOURCE = "/postings";

export function listPostings(): Promise<PostingResponse[]> {
  return httpClient.get<PostingResponse[]>(RESOURCE);
}

export function createPosting(
  request: CreatePostingRequest,
): Promise<PostingDetails> {
  return httpClient.post<PostingDetails>(RESOURCE, request);
}

export function getPosting(id: string): Promise<PostingDetails> {
  return httpClient.get<PostingDetails>(`${RESOURCE}/${id}`);
}

/** Deletes the ad and its match reports. */
export function deletePosting(id: string): Promise<void> {
  return httpClient.delete(`${RESOURCE}/${id}`);
}
