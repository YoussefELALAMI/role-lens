/**
 * Mirrors com.rolelens.api.job.dto.CvUploadResponse on the backend.
 * Endpoint: job/controller/CvController.java (/api/cv)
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
    description: string | null;
  }[];
  education: {
    degree: string;
    institution: string | null;
    fieldOfStudy: string | null;
    startDate: string | null;
    endDate: string | null;
  }[];
  /** Only skills whose quote was found in the CV text: the backend drops the others. */
  skills: { name: string; quote: string }[];
  languages: { name: string; proficiency: string | null }[];
}

export interface CvUploadResponse {
  id: string;
  /** The text extracted from the PDF, always present on a successful upload. */
  rawText: string;
  /** The model-derived fields are null when the analysis did not produce a result. */
  atsView: unknown;
  atsFindings: unknown;
  profile: CvProfile | null;
}

export function uploadCv(file: File): Promise<CvUploadResponse> {
  const formData = new FormData();
  formData.append("file", file);
  return httpClient.postForm<CvUploadResponse>("/cv", formData);
}
