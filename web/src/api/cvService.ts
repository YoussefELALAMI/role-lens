/**
 * Mirrors com.rolelens.api.job.dto.CvDetails on the backend.
 * Endpoints: job/controller/CvController.java (/api/cv)
 */
import { httpClient } from "./httpClient";

/** Matches the limit enforced by the backend (CvService.MAX_FILE_SIZE). */
export const MAX_CV_SIZE_BYTES = 5 * 1024 * 1024;

/** Mirrors com.rolelens.api.job.dto.CvProfile. Dates are "YYYY-MM", or "YYYY" when the CV gives only the year; a null endDate means ongoing. */
export interface CvProfile {
  experience: {
    title: string;
    employer: string | null;
    startDate: string;
    endDate: string | null;
  }[];
  education: {
    degree: string;
    institution: string | null;
    fieldOfStudy: string | null;
    startDate: string | null;
    endDate: string | null;
  }[];
  /** Each skill as the CV writes it, and the line that shows it best. The backend found them all in the CV. */
  skills: { name: string; quote: string }[];
  languages: { name: string; proficiency: string | null }[];
}

export interface CvDetails {
  id: string;
  fileName: string;
  /** The text extracted from the PDF. */
  rawText: string;
  /** The model-derived fields are null when the analysis did not produce a result. */
  atsView: unknown;
  atsFindings: unknown;
  profile: CvProfile | null;
  /** True when an earlier version of RoleLens read it. The PDF isn't kept: it has to be uploaded again. */
  outdated: boolean;
}

export function uploadCv(file: File): Promise<CvDetails> {
  const formData = new FormData();
  formData.append("file", file);
  return httpClient.postForm<CvDetails>("/cv", formData);
}

/** The last CV uploaded, or undefined when there is none yet. */
export function getCurrentCv(): Promise<CvDetails | undefined> {
  return httpClient.get<CvDetails | undefined>("/cv/current");
}
