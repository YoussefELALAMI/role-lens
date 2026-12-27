import { afterEach, beforeEach, expect, it, vi } from "vitest";
import { ApiError } from "./httpClient";
import { matchPosting, type MatchDetails } from "./matches";

const fetchMock = vi.fn<typeof fetch>();

beforeEach(() => {
  vi.stubGlobal("fetch", fetchMock);
});

afterEach(() => {
  fetchMock.mockReset();
  vi.unstubAllGlobals();
});

it("compares a saved ad with POST /api/postings/{id}/match", async () => {
  const report: MatchDetails = {
    id: "9",
    postingId: "2",
    cvId: "cv-1",
    createdAt: "2026-12-27T10:00:00Z",
    match: { requirements: [], knockouts: [], fitScore: null },
  };
  fetchMock.mockResolvedValue(new Response(JSON.stringify(report), { status: 201 }));

  await expect(matchPosting("2")).resolves.toEqual(report);

  const [url, init] = fetchMock.mock.calls[0];
  expect(url).toBe("/api/postings/2/match");
  expect(init?.method).toBe("POST");
  // The API knows the ad and the CV: there is nothing to send.
  expect(init?.body).toBeUndefined();
});

it("rejects with the server's message when there is nothing to compare", async () => {
  const message = "Upload your CV first, then compare it with this job ad.";
  fetchMock.mockResolvedValue(new Response(JSON.stringify({ message }), { status: 409 }));

  const error = await matchPosting("2").catch((e: unknown) => e);

  expect(error).toBeInstanceOf(ApiError);
  expect(error).toMatchObject({ status: 409, message });
});
