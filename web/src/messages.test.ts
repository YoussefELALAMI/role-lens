import { describe, expect, it } from "vitest";
import { ApiError } from "./api/httpClient";
import { adErrorFor, cvErrorFor, matchErrorFor, openErrorFor } from "./messages";

const BROKEN = [new ApiError(500, "An unexpected error occurred"), new ApiError(502, "Bad Gateway"), new TypeError("Failed to fetch")];

describe("cvErrorFor", () => {
  it.each([
    [400, "A PDF file is required", "Choose your CV as a PDF."],
    [413, "File must not exceed 5 MB", "Export your CV as a lighter PDF"],
    [400, "Only PDF files are accepted", "Save your CV as a PDF"],
    [400, "Invalid PDF file", "Export your CV again"],
    [400, "Could not parse PDF", "Export your CV again"],
    [400, "Could not read uploaded file", "Export your CV again"],
    [400, "PDF must contain between 1 and 100 pages", "Upload your CV only."],
    [400, "PDF contains no extractable text", "instead of scanning it"],
    [400, "Password-protected PDFs are not supported", "Save a copy without one"],
  ])("says what to do about a refused CV (%i %s)", (status, reason, advice) => {
    expect(cvErrorFor(new ApiError(status, reason))).toContain(advice);
  });

  it("shows a refusal it doesn't know as the API words it", () => {
    expect(cvErrorFor(new ApiError(400, "A new rule"))).toBe("A new rule");
  });

  it.each(BROKEN)("hides a technical failure behind a plain sentence (%s)", (failure) => {
    expect(cvErrorFor(failure)).toBe("The CV could not be uploaded. Try again in a moment.");
  });
});

describe("adErrorFor", () => {
  it("shows the API's refusals as they are, because they already say what to do", () => {
    const refusal = "This text doesn't look like a job ad. Paste one whole ad.";

    expect(adErrorFor(new ApiError(422, refusal))).toBe(refusal);
  });

  it.each(BROKEN)("hides a technical failure behind a plain sentence (%s)", (failure) => {
    expect(adErrorFor(failure)).toBe("The job ad could not be read. Your text is still here: try again in a moment.");
  });
});

describe("matchErrorFor and openErrorFor", () => {
  it("show the API's refusals as they are, because they already say what to do", () => {
    const refusal = "This job ad isn't saved here. Paste it again.";

    expect(matchErrorFor(new ApiError(404, refusal))).toBe(refusal);
    expect(openErrorFor(new ApiError(404, refusal))).toBe(refusal);
  });

  it.each(BROKEN)("hide a technical failure behind a plain sentence (%s)", (failure) => {
    expect(matchErrorFor(failure)).toBe(
      "The ad could not be compared with your CV this time. Try again in a moment.",
    );
    expect(openErrorFor(failure)).toBe("This ad could not be opened. Try again in a moment.");
  });
});
