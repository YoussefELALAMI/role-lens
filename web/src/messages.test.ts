import { describe, expect, it } from "vitest";
import { ApiError } from "./api/httpClient";
import { adErrorFor, cvErrorFor, matchErrorFor, openErrorFor } from "./messages";

const BROKEN = [
  new ApiError(500, "An unexpected error occurred"),
  new ApiError(502, "Bad Gateway", false),
  // In front of the API online, the host answers for it while it starts.
  new ApiError(503, "Service Unavailable", false),
  new ApiError(413, "Request failed with status 413", false),
  new TypeError("Failed to fetch"),
];

/** The API refuses these too when it has read enough for today, whatever was asked. */
const ENOUGH_FOR_TODAY = [
  new ApiError(429, "You have used your 25 readings of the day. Come back tomorrow."),
  new ApiError(503, "RoleLens has read all that it can read in one day. Come back tomorrow."),
];

describe("cvErrorFor", () => {
  it.each([
    [400, "A PDF file is required", "Choose your CV as a PDF."],
    [413, "File must not exceed 5 MB", "Export your CV as a lighter PDF"],
    [400, "Only PDF files are accepted", "Save your CV as a PDF"],
    [400, "Invalid PDF file", "Export your CV again"],
    [400, "Could not parse PDF", "Export your CV again"],
    [400, "Could not read uploaded file", "Export your CV again"],
    [400, "PDF must contain between 1 and 100 pages", "Upload your CV only."],
    [400, "PDF contains too much text", "50,000 characters at most"],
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

it.each(ENOUGH_FOR_TODAY)("says that the limit of the day is reached, for an ad, a CV and a report (%s)", (limit) => {
  expect(adErrorFor(limit)).toBe(limit.message);
  expect(cvErrorFor(limit)).toBe(limit.message);
  expect(matchErrorFor(limit)).toBe(limit.message);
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
