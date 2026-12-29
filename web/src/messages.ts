import { ApiError } from "./api/httpClient";

/* What to say when something fails: what went wrong, and what to do next. */

export const AD_TOO_LONG =
  "This text is too long: 30,000 characters at most. Paste the job ad only, without the rest of the page.";

export const AD_NOT_READ =
  "The ad is saved, but it could not be read this time. Its text is still here: read it again to retry.";

export const CV_TOO_BIG = "This file is over 5 MB. Export your CV as a lighter PDF, for example with smaller pictures.";

export const LAST_CV_NOT_LOADED =
  "The CV you uploaded last could not be loaded. Reload the page to try again, or upload it once more.";

export const CV_OUTDATED =
  "An earlier version of RoleLens read this CV, and missed some skills. The PDF itself isn't kept: upload it again to " +
  "see them all, with your match reports.";

export const CV_REPLACED = "Your CV was replaced in another window. Reload this page to see the last one.";

const CV_BROKEN = "This file could not be opened as a PDF. Export your CV again, then upload the new file.";

/** The API's refusals of a CV (CvService) say what is wrong, but not what to do about it. */
const CV_REFUSALS: Record<string, string> = {
  "A PDF file is required": "This file is empty. Choose your CV as a PDF.",
  "File must not exceed 5 MB": CV_TOO_BIG,
  "Only PDF files are accepted": "This file is not a PDF. Save your CV as a PDF, then upload it.",
  "Invalid PDF file": CV_BROKEN,
  "Could not parse PDF": CV_BROKEN,
  "Could not read uploaded file": CV_BROKEN,
  "PDF must contain between 1 and 100 pages": "This PDF is too long: 100 pages at most. Upload your CV only.",
  "PDF contains too much text": "This PDF has too much text: 50,000 characters at most. Upload your CV only.",
  "PDF contains no extractable text":
    "This PDF has no text to read: it is probably a scan. Export your CV as a PDF instead of scanning it.",
  "Password-protected PDFs are not supported": "This PDF needs a password. Save a copy without one, then upload it.",
};

/** The API's refusals of an ad already say what to do: they are shown as they are. */
export function adErrorFor(error: unknown): string {
  return refusal(error) ?? "The job ad could not be read. Your text is still here: try again in a moment.";
}

export function cvErrorFor(error: unknown): string {
  const reason = refusal(error);
  if (reason === null) return "The CV could not be uploaded. Try again in a moment.";
  return CV_REFUSALS[reason] ?? reason;
}

export function matchErrorFor(error: unknown): string {
  return refusal(error) ?? "The ad could not be compared with your CV this time. Try again in a moment.";
}

export function openErrorFor(error: unknown): string {
  return refusal(error) ?? "This ad could not be opened. Try again in a moment.";
}

/** Why the API said no. null when it broke or can't be reached: "Bad Gateway" helps nobody. */
function refusal(error: unknown): string | null {
  if (!(error instanceof ApiError) || !error.isFromApi) return null;
  // With 503 the API didn't break: it says that the model is down, that it is busy, or that it has read enough for today.
  return error.status < 500 || error.status === 503 ? error.message : null;
}
