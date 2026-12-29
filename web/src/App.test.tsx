import { render, screen, waitFor, within } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import App from "./App";
import { getCurrentCv, MAX_CV_SIZE_BYTES, uploadCv, type CvDetails } from "./api/cvService";
import { ApiError } from "./api/httpClient";
import { matchPosting, type MatchDetails } from "./api/matches";
import {
  createPosting,
  deletePosting,
  getPosting,
  listPostings,
  MAX_AD_LENGTH,
  type PostingDetails,
  type PostingResponse,
} from "./api/postings";

// Replace only the network calls. ApiError stays real, so the app's
// `instanceof ApiError` checks run exactly as they do in the browser.
vi.mock("./api/cvService", async (importOriginal) => ({
  ...(await importOriginal<typeof import("./api/cvService")>()),
  uploadCv: vi.fn(),
  getCurrentCv: vi.fn(),
}));
vi.mock("./api/postings", async (importOriginal) => ({
  ...(await importOriginal<typeof import("./api/postings")>()),
  listPostings: vi.fn(),
  createPosting: vi.fn(),
  getPosting: vi.fn(),
  deletePosting: vi.fn(),
}));
vi.mock("./api/matches", () => ({ matchPosting: vi.fn() }));

const uploadCvMock = vi.mocked(uploadCv);
const getCurrentCvMock = vi.mocked(getCurrentCv);
const listPostingsMock = vi.mocked(listPostings);
const createPostingMock = vi.mocked(createPosting);
const getPostingMock = vi.mocked(getPosting);
const deletePostingMock = vi.mocked(deletePosting);
const matchPostingMock = vi.mocked(matchPosting);

const AD = "Backend Engineer at Acme\nYou know Kafka";

function posting(overrides: Partial<PostingResponse> = {}): PostingResponse {
  return {
    id: "1",
    title: "Backend Engineer",
    company: null,
    createdAt: "2026-11-05T10:00:00Z",
    ...overrides,
  };
}

/** The answer to saving an ad that the model could read. */
function savedAd(overrides: Partial<PostingDetails> = {}): PostingDetails {
  return {
    ...posting({ company: "Acme" }),
    text: AD,
    posting: {
      title: "Backend Engineer",
      company: "Acme",
      language: "en",
      location: "Lyon",
      remote: null,
      mustHaves: [{ id: "R1", type: "technology", text: "Kafka" }],
      niceToHaves: [],
      yearsRequired: null,
      languagesRequired: [],
    },
    ...overrides,
  };
}

function adBox(): HTMLElement {
  return screen.getByRole("textbox", { name: "Job ad" });
}

async function pasteAndRead(text: string) {
  await userEvent.click(adBox());
  await userEvent.paste(text);
  await userEvent.click(screen.getByRole("button", { name: "Read this ad" }));
}

/** Waits until the ad is on screen as a document. */
function adTitle(name = "Backend Engineer") {
  return screen.findByRole("heading", { level: 2, name });
}

/** The saved list only: the ad that was just read has the same title. */
function savedList() {
  return within(screen.getByRole("region", { name: /^Saved job ads/ }));
}

function cvResponse(rawText: string, overrides: Partial<CvDetails> = {}): CvDetails {
  return {
    id: "cv-1",
    fileName: "jane-cv.pdf",
    rawText,
    atsView: null,
    atsFindings: [],
    profile: null,
    outdated: false,
    ...overrides,
  };
}

/** The comparison of savedAd() with cvResponse(). */
function matchReport(fitScore = 72, overrides: Partial<MatchDetails> = {}): MatchDetails {
  return {
    id: "report-1",
    postingId: "1",
    cvId: "cv-1",
    createdAt: "2026-11-05T10:00:05Z",
    match: {
      requirements: [
        {
          id: "R1",
          type: "technology",
          text: "Kafka",
          status: "covered",
          weight: 1.5,
          cvQuote: "Kafka consumers",
          reason: "The CV names it.",
        },
      ],
      knockouts: [],
      fitScore,
    },
    ...overrides,
  };
}

/** The buttons that choose what is on screen. A small screen has them all in one place. */
function views() {
  return within(screen.getByRole("navigation", { name: "Show" }));
}

/** The view on a small screen, where only one shows at a time. */
function viewOnScreen(): string | null | undefined {
  return views()
    .getAllByRole("button")
    .find((button) => button.getAttribute("aria-pressed") === "true")?.textContent;
}

function pdfFile(name = "jane-cv.pdf"): File {
  return new File(["%PDF-1.4"], name, { type: "application/pdf" });
}

/** Renders the app and waits for the first loads: the saved ads and the last CV. */
async function renderApp() {
  const view = render(<App />);
  await waitFor(() => expect(listPostingsMock).toHaveBeenCalled());
  await waitFor(() => expect(getCurrentCvMock).toHaveBeenCalled());
  const fileInput = view.container.querySelector<HTMLInputElement>('input[type="file"]')!;
  return { ...view, fileInput };
}

function deferred<T>() {
  let resolve!: (value: T) => void;
  let reject!: (reason: unknown) => void;
  const promise = new Promise<T>((res, rej) => {
    resolve = res;
    reject = rej;
  });
  return { promise, resolve, reject };
}

beforeEach(() => {
  vi.resetAllMocks();
  listPostingsMock.mockResolvedValue([]);
  getCurrentCvMock.mockResolvedValue(undefined);
  matchPostingMock.mockResolvedValue(matchReport());
});

describe("the page", () => {
  it("has one main heading, a title for each side and the two inputs", async () => {
    await renderApp();

    expect(screen.getByRole("heading", { level: 1, name: "See exactly where you stand." })).toBeInTheDocument();
    expect(screen.getByRole("heading", { level: 2, name: "The job ad" })).toBeInTheDocument();
    expect(screen.getByRole("heading", { level: 2, name: "Your CV" })).toBeInTheDocument();
    expect(screen.getByRole("button", { name: "Upload CV" })).toBeInTheDocument();
    expect(adBox()).toBeInTheDocument();
  });

  it("has no class or id that ad blockers hide", async () => {
    // Their lists hide ".page-ad" on every website: that name once made half of this page disappear.
    listPostingsMock.mockResolvedValue([posting()]);
    createPostingMock.mockResolvedValue(savedAd());
    uploadCvMock.mockResolvedValue(cvResponse("Jane Doe"));
    const { container, fileInput } = await renderApp();
    const names = () => [...container.querySelectorAll("*")].flatMap((element) => [element.id, ...element.classList]);
    const onHome = names();
    await userEvent.upload(fileInput, pdfFile());
    await pasteAndRead(AD);
    await screen.findByText("72");
    await userEvent.click(savedList().getByRole("button", { name: "Delete Backend Engineer" }));

    expect([...onHome, ...names()].filter((name) => /(^|[-_])ads?([-_]|$)/i.test(name))).toEqual([]);
  });

  it("has one main button at a time, the next thing to do", async () => {
    createPostingMock.mockResolvedValue(savedAd());
    uploadCvMock.mockResolvedValue(cvResponse("Jane Doe"));
    const { container, fileInput } = await renderApp();
    const mainButtons = () => [...container.querySelectorAll(".btn-main")].map((button) => button.textContent);
    expect(mainButtons()).toEqual(["Read this ad"]);

    await pasteAndRead(AD);
    await adTitle();
    expect(mainButtons()).toEqual(["Upload CV"]);

    await userEvent.upload(fileInput, pdfFile());
    await screen.findByText("Jane Doe");
    expect(mainButtons()).toEqual([]);
  });

  it("keeps the CV on screen when the job ad is refused", async () => {
    uploadCvMock.mockResolvedValue(cvResponse("Jane Doe"));
    createPostingMock.mockRejectedValue(new ApiError(422, "This text doesn't look like a job ad."));
    const { fileInput } = await renderApp();
    await userEvent.upload(fileInput, pdfFile());

    await pasteAndRead("My favourite recipe");

    // One error, on the side it is about.
    const error = await screen.findByRole("alert");
    expect(screen.getByRole("region", { name: "The job ad" })).toContainElement(error);
    expect(screen.getByText("Jane Doe")).toBeInTheDocument();
  });
});

describe("the example", () => {
  it("shows what a result looks like while nothing is saved", async () => {
    await renderApp();

    const example = within(await screen.findByRole("region", { name: "Example" }));

    expect(example.getAllByRole("button").map((note) => note.textContent)).toEqual([
      "Required experience",
      "Required technology",
      "Required language",
      "A plus technology",
    ]);
    expect(example.getByText("Not stated")).toBeInTheDocument();
  });

  it("gives its place to the saved ads", async () => {
    listPostingsMock.mockResolvedValue([posting()]);
    await renderApp();

    expect(await screen.findByText("Backend Engineer")).toBeInTheDocument();
    expect(screen.queryByRole("region", { name: "Example" })).not.toBeInTheDocument();
  });

  it("leaves as soon as there is a real result", async () => {
    uploadCvMock.mockResolvedValue(cvResponse("Jane Doe"));
    const { fileInput } = await renderApp();
    expect(await screen.findByRole("region", { name: "Example" })).toBeInTheDocument();

    await userEvent.upload(fileInput, pdfFile());

    expect(await screen.findByText("Jane Doe")).toBeInTheDocument();
    expect(screen.queryByRole("region", { name: "Example" })).not.toBeInTheDocument();
  });
});

describe("saved job ads", () => {
  it("lists the saved ads with their company and count", async () => {
    listPostingsMock.mockResolvedValue([
      posting({ id: "1", title: "Backend Engineer", company: "Acme" }),
      posting({ id: "2", title: "Platform Engineer", company: null }),
    ]);

    await renderApp();

    expect(await screen.findByText("Backend Engineer")).toBeInTheDocument();
    expect(screen.getByText("Acme")).toBeInTheDocument();
    expect(screen.getByText("Platform Engineer")).toBeInTheDocument();
    expect(screen.getByRole("heading", { name: "Saved job ads 2" })).toBeInTheDocument();
    expect(savedList().getAllByRole("button", { name: /^Delete/ })).toHaveLength(2);
  });

  it("shows the date each ad was saved, with the month in letters", async () => {
    listPostingsMock.mockResolvedValue([posting({ createdAt: "2026-11-05T10:00:00Z" })]);

    await renderApp();

    expect(await screen.findByText("5 Nov 2026")).toBeInTheDocument();
  });

  it("falls back to (untitled) when an ad has no title", async () => {
    listPostingsMock.mockResolvedValue([posting({ title: null })]);

    await renderApp();

    expect(await screen.findByText("(untitled)")).toBeInTheDocument();
  });

  it("tells the user what to do when nothing is saved", async () => {
    await renderApp();

    expect(await screen.findByText("Nothing saved yet. Every ad you read is kept here.")).toBeInTheDocument();
  });

  it("says that the saved ads cannot be loaded, not that there are none", async () => {
    listPostingsMock.mockRejectedValue(new Error("network down"));

    await renderApp();

    expect(await screen.findByRole("alert")).toHaveTextContent("Could not load saved ads.");
    expect(screen.queryByText(/Nothing saved yet/)).not.toBeInTheDocument();
  });

  it("says that it is loading the saved ads", async () => {
    const pending = deferred<PostingResponse[]>();
    listPostingsMock.mockReturnValue(pending.promise);
    await renderApp();

    expect(screen.getByText("Loading saved ads…")).toBeInTheDocument();

    pending.resolve([posting()]);
    expect(await screen.findByText("Backend Engineer")).toBeInTheDocument();
    expect(screen.queryByText("Loading saved ads…")).not.toBeInTheDocument();
  });

  it("shows that a second try is under way, and says so when it fails too", async () => {
    listPostingsMock.mockRejectedValueOnce(new Error("network down"));
    await renderApp();
    const retry = deferred<PostingResponse[]>();
    listPostingsMock.mockReturnValueOnce(retry.promise);

    await userEvent.click(await screen.findByRole("button", { name: "Try again" }));

    expect(screen.queryByRole("alert")).not.toBeInTheDocument();
    expect(screen.getByText("Loading saved ads…")).toBeInTheDocument();

    retry.reject(new Error("network still down"));
    expect(await screen.findByRole("alert")).toHaveTextContent("Could not load saved ads.");
  });

  it("loads the saved ads when asked to try again", async () => {
    listPostingsMock.mockRejectedValueOnce(new Error("network down"));
    listPostingsMock.mockResolvedValueOnce([posting()]);
    await renderApp();

    await userEvent.click(await screen.findByRole("button", { name: "Try again" }));

    expect(await screen.findByText("Backend Engineer")).toBeInTheDocument();
    expect(screen.queryByRole("alert")).not.toBeInTheDocument();
  });

  it("can be reached from the top of a long ad", async () => {
    createPostingMock.mockResolvedValue(savedAd());
    const { container } = await renderApp();
    listPostingsMock.mockResolvedValue([posting()]);

    await pasteAndRead(AD);

    const link = await screen.findByRole("link", { name: "Saved job ads" });
    await savedList().findByText("Backend Engineer");
    expect(container.querySelector(link.getAttribute("href")!)).toBeInTheDocument();
  });
});

describe("uploading a CV", () => {
  it("sends the file and shows what an ATS sees", async () => {
    uploadCvMock.mockResolvedValue(cvResponse("Jane Doe\nBackend Engineer"));
    const { fileInput } = await renderApp();
    const file = pdfFile();

    await userEvent.upload(fileInput, file);

    expect(uploadCvMock).toHaveBeenCalledWith(file);
    expect(await screen.findByText(/What an ATS sees/)).toBeInTheDocument();
    expect(screen.getByText("Jane Doe")).toBeInTheDocument();
    expect(screen.getByText("Backend Engineer")).toBeInTheDocument();
    // The page now names the file that was read, and offers a replacement.
    expect(screen.getByText("jane-cv.pdf")).toBeInTheDocument();
    expect(screen.getByRole("button", { name: "Replace CV" })).toBeInTheDocument();
  });

  it("shows what it is doing while the CV is being read", async () => {
    const pending = deferred<CvDetails>();
    uploadCvMock.mockReturnValue(pending.promise);
    const { fileInput } = await renderApp();

    await userEvent.upload(fileInput, pdfFile());

    expect(screen.getByRole("button", { name: "Reading your CV…" })).toBeDisabled();
    expect(screen.getByText("jane-cv.pdf")).toBeInTheDocument();
    expect(screen.getByText(/Reading its text, then its skills/)).toBeInTheDocument();

    pending.resolve(cvResponse("Jane Doe"));
    expect(await screen.findByText("Jane Doe")).toBeInTheDocument();
    expect(screen.queryByText(/Reading its text/)).not.toBeInTheDocument();
  });

  it("says what is wrong with a refused file, and what to do", async () => {
    uploadCvMock.mockRejectedValue(new ApiError(400, "PDF contains no extractable text"));
    const { fileInput } = await renderApp();

    await userEvent.upload(fileInput, pdfFile());

    expect(await screen.findByRole("alert")).toHaveTextContent("This PDF has no text to read");
    expect(screen.queryByText(/What an ATS sees/)).not.toBeInTheDocument();
    expect(screen.getByRole("button", { name: "Upload CV" })).toBeEnabled();
  });

  it("refuses a file over 5 MB without sending it", async () => {
    const { fileInput } = await renderApp();
    const tooBig = new File([new Uint8Array(MAX_CV_SIZE_BYTES + 1)], "big.pdf", { type: "application/pdf" });

    await userEvent.upload(fileInput, tooBig);

    expect(await screen.findByRole("alert")).toHaveTextContent("This file is over 5 MB.");
    expect(uploadCvMock).not.toHaveBeenCalled();
  });

  it("accepts a file of exactly 5 MB", async () => {
    uploadCvMock.mockResolvedValue(cvResponse("Jane Doe"));
    const { fileInput } = await renderApp();
    const exactly = new File([new Uint8Array(MAX_CV_SIZE_BYTES)], "limit.pdf", { type: "application/pdf" });

    await userEvent.upload(fileInput, exactly);

    expect(uploadCvMock).toHaveBeenCalledWith(exactly);
  });

  it("keeps the last CV when the next file is refused, and says which file that is", async () => {
    uploadCvMock.mockResolvedValueOnce(cvResponse("First CV text", { fileName: "first.pdf" }));
    const { fileInput } = await renderApp();
    await userEvent.upload(fileInput, pdfFile("first.pdf"));
    expect(await screen.findByText("First CV text")).toBeInTheDocument();

    uploadCvMock.mockRejectedValueOnce(new ApiError(400, "Invalid PDF file"));
    await userEvent.upload(fileInput, pdfFile("second.pdf"));

    // The API still has the first one, and compares the ads with it.
    expect(await screen.findByRole("alert")).toHaveTextContent("second.pdf This file could not be opened as a PDF.");
    expect(screen.getByText("first.pdf")).toBeInTheDocument();
    expect(screen.getByText("First CV text")).toBeInTheDocument();
  });

  it("replaces the CV and clears the old error after a successful upload", async () => {
    uploadCvMock.mockRejectedValueOnce(new ApiError(400, "Invalid PDF file"));
    const { fileInput } = await renderApp();
    await userEvent.upload(fileInput, pdfFile("bad.pdf"));
    expect(await screen.findByRole("alert")).toBeInTheDocument();

    uploadCvMock.mockResolvedValueOnce(cvResponse("Good CV text"));
    await userEvent.upload(fileInput, pdfFile("good.pdf"));

    expect(await screen.findByText("Good CV text")).toBeInTheDocument();
    expect(screen.queryByRole("alert")).not.toBeInTheDocument();
  });
});

describe("reading a job ad", () => {
  it("keeps the button disabled until there is some text", async () => {
    await renderApp();
    const button = screen.getByRole("button", { name: "Read this ad" });

    expect(button).toBeDisabled();

    await userEvent.type(adBox(), "   ");
    expect(button).toBeDisabled();

    await userEvent.type(adBox(), "Backend Engineer");
    expect(button).toBeEnabled();
  });

  it("saves the trimmed text as a pasted ad and reloads the list", async () => {
    createPostingMock.mockResolvedValue(savedAd({ title: "Data Engineer" }));
    await renderApp();
    listPostingsMock.mockResolvedValue([posting({ title: "Data Engineer" })]);

    await pasteAndRead("  Data Engineer at Acme  ");

    expect(await savedList().findByText("Data Engineer")).toBeInTheDocument();
    expect(createPostingMock).toHaveBeenCalledWith({ source: "PASTE", text: "Data Engineer at Acme" });
    // Once on load, once after saving.
    expect(listPostingsMock).toHaveBeenCalledTimes(2);
  });

  it("shows the ad with what it asks for marked in its own text", async () => {
    createPostingMock.mockResolvedValue(savedAd());
    await renderApp();

    await pasteAndRead(AD);

    expect(await adTitle()).toBeInTheDocument();
    expect(screen.getByText("Kafka", { selector: "mark" })).toBeInTheDocument();
    expect(screen.getByRole("button", { name: "Required technology" })).toBeInTheDocument();
    expect(screen.getByText("Backend Engineer at Acme")).toBeInTheDocument();
  });

  it("shows the text while it is being read, and can't send it twice", async () => {
    const pending = deferred<PostingDetails>();
    createPostingMock.mockReturnValue(pending.promise);
    await renderApp();

    await pasteAndRead(AD);

    expect(await adTitle("Reading the job ad…")).toBeInTheDocument();
    expect(screen.getByText("You know Kafka")).toBeInTheDocument();
    expect(screen.queryByRole("button", { name: "Read this ad" })).not.toBeInTheDocument();

    pending.resolve(savedAd());
    expect(await adTitle()).toBeInTheDocument();
  });

  it("takes the keyboard to the result, but leaves alone someone who is typing elsewhere", async () => {
    const pending = deferred<CvDetails>();
    uploadCvMock.mockReturnValue(pending.promise);
    createPostingMock.mockResolvedValue(savedAd());
    const { fileInput } = await renderApp();

    await userEvent.upload(fileInput, pdfFile());
    await userEvent.click(adBox());
    pending.resolve(cvResponse("Jane Doe"));
    await screen.findByText("Jane Doe");
    expect(adBox()).toHaveFocus();

    await pasteAndRead(AD);
    expect(await adTitle()).toHaveFocus();
  });

  it("keeps the text when the ad is saved but could not be read, so that a second try is one click", async () => {
    createPostingMock.mockResolvedValue(savedAd({ posting: null }));
    await renderApp();

    await pasteAndRead("Backend Engineer at Acme");

    expect(await screen.findByRole("alert")).toHaveTextContent("could not be read this time");
    // Its title is only a guess, the first line of the text: don't show it as if the ad had been read.
    expect(screen.queryByRole("heading", { name: "Backend Engineer" })).not.toBeInTheDocument();
    expect(adBox()).toHaveValue("Backend Engineer at Acme");
    expect(adBox()).toHaveFocus();
    expect(screen.getByRole("button", { name: "Read this ad" })).toBeEnabled();
  });

  it("shows the API's message and keeps the text when the ad is refused", async () => {
    createPostingMock.mockRejectedValue(new ApiError(422, "This text is too short to be a job ad."));
    await renderApp();

    await pasteAndRead("Backend Engineer");

    expect(await screen.findByRole("alert")).toHaveTextContent("This text is too short to be a job ad.");
    // Nothing is lost: the user can fix the problem and try again.
    expect(adBox()).toHaveValue("Backend Engineer");
  });

  it("refuses a text that is too long without sending it", async () => {
    await renderApp();

    await pasteAndRead("a".repeat(MAX_AD_LENGTH + 1));

    expect(await screen.findByRole("alert")).toHaveTextContent("30,000 characters at most");
    expect(createPostingMock).not.toHaveBeenCalled();
  });
});

describe("reading another ad", () => {
  async function readFirstAd() {
    createPostingMock.mockResolvedValueOnce(savedAd());
    await pasteAndRead(AD);
    await adTitle();
  }

  it("opens an empty box, ready to paste, with a way back to the last ad", async () => {
    await renderApp();
    await readFirstAd();

    await userEvent.click(screen.getByRole("button", { name: "Read another ad" }));

    expect(adBox()).toHaveValue("");
    expect(adBox()).toHaveFocus();
    expect(screen.queryByText("Kafka")).not.toBeInTheDocument();

    await userEvent.click(screen.getByRole("button", { name: "Back to Backend Engineer" }));

    expect(await adTitle()).toBeInTheDocument();
    expect(screen.getByText("Kafka")).toBeInTheDocument();
  });

  it("shows the new ad in place of the last one", async () => {
    await renderApp();
    await readFirstAd();
    const next = savedAd({ title: "Data Engineer", text: "Data Engineer" });
    createPostingMock.mockResolvedValueOnce(next);

    await userEvent.click(screen.getByRole("button", { name: "Read another ad" }));
    await pasteAndRead("Data Engineer");

    expect(await adTitle("Data Engineer")).toBeInTheDocument();
    expect(screen.queryByText("You know Kafka")).not.toBeInTheDocument();
  });

  it("never shows a refusal beside the last ad, and doesn't lose that ad either", async () => {
    await renderApp();
    await readFirstAd();
    createPostingMock.mockRejectedValueOnce(new ApiError(422, "This text doesn't look like a job ad."));

    await userEvent.click(screen.getByRole("button", { name: "Read another ad" }));
    await pasteAndRead("My favourite recipe");

    expect(await screen.findByRole("alert")).toHaveTextContent("This text doesn't look like a job ad.");
    expect(screen.queryByText("Kafka")).not.toBeInTheDocument();

    await userEvent.click(screen.getByRole("button", { name: "Back to Backend Engineer" }));

    expect(screen.getByText("Kafka")).toBeInTheDocument();
    expect(screen.queryByRole("alert")).not.toBeInTheDocument();
  });
});

describe("the CV of the last visit", () => {
  const LAST_CV = cvResponse("Jane Doe\nKafka consumers", {
    profile: {
      experience: [],
      education: [],
      skills: [{ name: "Kafka", quote: "Kafka consumers" }],
      languages: [],
    },
  });

  it("is named on the home page, and opens when it is asked for", async () => {
    getCurrentCvMock.mockResolvedValue(LAST_CV);
    await renderApp();

    expect(await screen.findByText("jane-cv.pdf")).toBeInTheDocument();
    expect(screen.getByText("1 skill found")).toBeInTheDocument();
    expect(screen.queryByText("Jane Doe")).not.toBeInTheDocument();

    await userEvent.click(screen.getByRole("button", { name: "See it" }));

    expect(screen.getByText("Jane Doe")).toBeInTheDocument();
    expect(uploadCvMock).not.toHaveBeenCalled();
  });

  it("is compared with the next ad, without another upload", async () => {
    getCurrentCvMock.mockResolvedValue(LAST_CV);
    createPostingMock.mockResolvedValue(savedAd());
    await renderApp();

    await pasteAndRead(AD);

    expect(await screen.findByText("72")).toBeInTheDocument();
    expect(screen.getByText("Jane Doe")).toBeInTheDocument();
    expect(uploadCvMock).not.toHaveBeenCalled();
  });

  it("has to be uploaded again when an earlier version read it: a report would call skills missing", async () => {
    getCurrentCvMock.mockResolvedValue({ ...LAST_CV, outdated: true });
    createPostingMock.mockResolvedValue(savedAd());
    const { container } = await renderApp();
    expect(await screen.findByText(/An earlier version of RoleLens read this CV/)).toBeInTheDocument();

    await pasteAndRead(AD);
    await adTitle();

    expect(matchPostingMock).not.toHaveBeenCalled();
    expect(views().queryByRole("button", { name: "Report" })).not.toBeInTheDocument();
    expect(container.querySelector(".btn-main")).toHaveTextContent("Upload it again");
  });

  it("says that it could not be loaded, until there is another one", async () => {
    getCurrentCvMock.mockRejectedValue(new Error("network down"));
    uploadCvMock.mockResolvedValue(cvResponse("Jane Doe"));
    const { fileInput } = await renderApp();
    expect(await screen.findByRole("alert")).toHaveTextContent("The CV you uploaded last could not be loaded.");

    await userEvent.upload(fileInput, pdfFile());

    expect(await screen.findByText("Jane Doe")).toBeInTheDocument();
    expect(screen.queryByRole("alert")).not.toBeInTheDocument();
  });

  it("never replaces a CV that was uploaded while it was loading", async () => {
    const pending = deferred<CvDetails | undefined>();
    getCurrentCvMock.mockReturnValue(pending.promise);
    uploadCvMock.mockResolvedValue(cvResponse("The new CV", { id: "cv-2", fileName: "new.pdf" }));
    const { fileInput } = await renderApp();
    await userEvent.upload(fileInput, pdfFile("new.pdf"));
    await screen.findByText("The new CV");

    pending.resolve(LAST_CV);

    await expect(screen.findByText("Jane Doe", {}, { timeout: 50 })).rejects.toThrow();
    expect(screen.getByText("new.pdf")).toBeInTheDocument();
  });
});

describe("the match report", () => {
  /** An ad and a CV, read one after the other. */
  async function readBoth(cv = cvResponse("Jane Doe\nKafka consumers")) {
    createPostingMock.mockResolvedValue(savedAd());
    uploadCvMock.mockResolvedValue(cv);
    const { container, fileInput } = await renderApp();
    await pasteAndRead(AD);
    await adTitle();
    await userEvent.upload(fileInput, pdfFile());
    return { container, fileInput };
  }

  it("comes by itself as soon as there is an ad and a CV", async () => {
    await readBoth();

    expect(await screen.findByText("72")).toBeVisible();
    expect(matchPostingMock).toHaveBeenCalledExactlyOnceWith("1");
    expect(screen.getByText("Backend Engineer at Acme")).not.toBeVisible();
  });

  it("leaves its place to the job ad, and takes it back", async () => {
    await readBoth();
    await screen.findByText("72");
    const thisAd = within(screen.getByRole("navigation", { name: "This ad" }));

    await userEvent.click(thisAd.getByRole("button", { name: "Job ad" }));
    expect(screen.getByText("Backend Engineer at Acme")).toBeVisible();
    expect(screen.queryByText("72")).not.toBeInTheDocument();

    await userEvent.click(thisAd.getByRole("button", { name: "Report" }));
    expect(screen.getByText("72")).toBeVisible();
    // The answer is still there: nothing is compared twice.
    expect(matchPostingMock).toHaveBeenCalledTimes(1);
  });

  it("shows in the CV the line that proves a requirement", async () => {
    const { container } = await readBoth();

    await userEvent.click(await screen.findByRole("button", { name: "Show in your CV: Kafka consumers" }));

    const chosen = [...container.querySelectorAll(".is-chosen .line")].map((line) => line.textContent);
    expect(chosen).toEqual(["Kafka consumers"]);
    expect(viewOnScreen()).toBe("Your CV");
  });

  it("is made again for another CV", async () => {
    const { fileInput } = await readBoth();
    await screen.findByText("72");
    uploadCvMock.mockResolvedValue(cvResponse("The new CV", { id: "cv-2" }));
    matchPostingMock.mockResolvedValue(matchReport(35, { cvId: "cv-2" }));

    await userEvent.upload(fileInput, pdfFile());

    expect(await screen.findByText("35")).toBeInTheDocument();
    expect(screen.queryByText("72")).not.toBeInTheDocument();
  });

  it("says why it isn't there, and can try again", async () => {
    matchPostingMock.mockRejectedValueOnce(new ApiError(503, "Service Unavailable", false));
    await readBoth();
    expect(await screen.findByRole("alert")).toHaveTextContent("The ad could not be compared with your CV this time.");

    await userEvent.click(screen.getByRole("button", { name: "Try again" }));

    expect(await screen.findByText("72")).toBeInTheDocument();
    expect(screen.queryByRole("alert")).not.toBeInTheDocument();
  });

  it("is never the report of a CV that is not on screen", async () => {
    matchPostingMock.mockResolvedValue(matchReport(72, { cvId: "cv-from-another-window" }));
    await readBoth();

    expect(await screen.findByRole("alert")).toHaveTextContent("Your CV was replaced in another window.");
    expect(screen.queryByText("72")).not.toBeInTheDocument();
  });

  it("is never the late report of the last ad", async () => {
    const late = deferred<MatchDetails>();
    matchPostingMock.mockReturnValueOnce(late.promise);
    listPostingsMock.mockResolvedValue([posting({ id: "2", title: "Data Engineer" })]);
    getPostingMock.mockResolvedValue(savedAd({ id: "2", title: "Data Engineer" }));
    await readBoth();
    await screen.findByText(/Comparing the ad with your CV/);
    matchPostingMock.mockResolvedValue(matchReport(35, { postingId: "2" }));

    await userEvent.click(savedList().getByRole("button", { name: "Data Engineer" }));
    expect(await screen.findByText("35")).toBeInTheDocument();
    late.resolve(matchReport(72));

    await expect(screen.findByText("72", {}, { timeout: 50 })).rejects.toThrow();
    expect(screen.getByText("35")).toBeInTheDocument();
  });
});

describe("opening a saved ad", () => {
  beforeEach(() => {
    listPostingsMock.mockResolvedValue([posting(), posting({ id: "2", title: "Data Engineer" })]);
    getPostingMock.mockImplementation(async (id) => (id === "1" ? savedAd() : savedAd({ id, title: "Data Engineer" })));
  });

  async function open(title: string) {
    await userEvent.click(await screen.findByRole("button", { name: title }));
  }

  it("shows it as it was read, without reading it again", async () => {
    await renderApp();

    await open("Backend Engineer");

    expect(await adTitle()).toHaveFocus();
    expect(screen.getByText("Kafka", { selector: "mark" })).toBeInTheDocument();
    expect(getPostingMock).toHaveBeenCalledExactlyOnceWith("1");
    expect(createPostingMock).not.toHaveBeenCalled();
    expect(savedList().getByText("open now")).toBeInTheDocument();
  });

  it("reads it now when it could not be read before", async () => {
    getPostingMock.mockResolvedValue(savedAd({ posting: null }));
    createPostingMock.mockResolvedValue(savedAd());
    await renderApp();

    await open("Backend Engineer");

    expect(await adTitle()).toBeInTheDocument();
    expect(createPostingMock).toHaveBeenCalledExactlyOnceWith({ source: "PASTE", text: AD });
  });

  it("keeps what is in the box for later", async () => {
    await renderApp();
    await userEvent.type(adBox(), "Another ad, not read yet");

    await open("Backend Engineer");
    await adTitle();
    await userEvent.click(screen.getByRole("button", { name: "Read another ad" }));

    expect(adBox()).toHaveValue("Another ad, not read yet");
  });

  it("keeps the ad on screen when another one can't be opened", async () => {
    await renderApp();
    await open("Backend Engineer");
    await adTitle();
    getPostingMock.mockRejectedValue(new ApiError(404, "This job ad isn't saved here. Paste it again."));

    await open("Data Engineer");

    expect(await savedList().findByRole("alert")).toHaveTextContent("This job ad isn't saved here. Paste it again.");
    expect(await adTitle()).toBeInTheDocument();
  });

  it("shows the last one that was asked for, whichever comes first", async () => {
    const slow = deferred<PostingDetails>();
    getPostingMock.mockReturnValueOnce(slow.promise);
    await renderApp();

    await open("Backend Engineer");
    await open("Data Engineer");
    expect(await adTitle("Data Engineer")).toBeInTheDocument();
    slow.resolve(savedAd());

    await expect(screen.findByRole("heading", { name: "Backend Engineer" }, { timeout: 50 })).rejects.toThrow();
  });
});

describe("deleting a saved ad", () => {
  beforeEach(() => {
    listPostingsMock.mockResolvedValue([posting(), posting({ id: "2", title: "Data Engineer" })]);
    getPostingMock.mockResolvedValue(savedAd());
    deletePostingMock.mockResolvedValue(undefined);
  });

  async function remove(title: string) {
    await userEvent.click(await savedList().findByRole("button", { name: `Delete ${title}` }));
    await userEvent.click(savedList().getByRole("button", { name: "Delete" }));
  }

  it("takes it out of the list", async () => {
    await renderApp();

    await remove("Backend Engineer");

    expect(deletePostingMock).toHaveBeenCalledExactlyOnceWith("1");
    await waitFor(() => expect(savedList().queryByText("Backend Engineer")).not.toBeInTheDocument());
    expect(savedList().getByText("Data Engineer")).toBeInTheDocument();
  });

  it("gives the box back when it is the ad on screen, beside the CV", async () => {
    getCurrentCvMock.mockResolvedValue(cvResponse("Jane Doe"));
    await renderApp();
    await userEvent.click(await screen.findByRole("button", { name: "Backend Engineer" }));
    await screen.findByText("72");

    await remove("Backend Engineer");

    await waitFor(() => expect(adBox()).toBeInTheDocument());
    expect(screen.queryByText("72")).not.toBeInTheDocument();
    expect(screen.queryByRole("button", { name: /^Back to/ })).not.toBeInTheDocument();
    expect(screen.getByText("Jane Doe")).toBeInTheDocument();
  });

  it("leaves the ad on screen when it is another one", async () => {
    await renderApp();
    await userEvent.click(await screen.findByRole("button", { name: "Backend Engineer" }));
    await adTitle();

    await remove("Data Engineer");

    await waitFor(() => expect(savedList().queryByText("Data Engineer")).not.toBeInTheDocument());
    expect(await adTitle()).toBeInTheDocument();
  });
});

describe("small screens, where one view shows at a time", () => {
  function scrollTo(y: number) {
    vi.stubGlobal("scrollY", y);
  }

  afterEach(() => {
    vi.unstubAllGlobals();
  });

  it("shows everything on the home page, so there is nothing to choose", async () => {
    await renderApp();

    expect(screen.queryByRole("navigation")).not.toBeInTheDocument();
  });

  it("goes to the CV when it is the only thing to read", async () => {
    uploadCvMock.mockResolvedValue(cvResponse("Jane Doe"));
    const { fileInput } = await renderApp();

    await userEvent.upload(fileInput, pdfFile());

    await screen.findByText("Jane Doe");
    expect(viewOnScreen()).toBe("Your CV");
  });

  it("goes from the CV to the report once the CV is read", async () => {
    uploadCvMock.mockResolvedValue(cvResponse("Jane Doe"));
    createPostingMock.mockResolvedValue(savedAd());
    const { fileInput } = await renderApp();
    await pasteAndRead(AD);
    await adTitle();
    expect(viewOnScreen()).toBe("Job ad");
    await userEvent.click(views().getByRole("button", { name: "Your CV" }));

    await userEvent.upload(fileInput, pdfFile());

    await screen.findByText("72");
    expect(viewOnScreen()).toBe("Report");
    expect(views().getAllByRole("button").map((button) => button.textContent)).toEqual(["Report", "Job ad", "Your CV"]);
  });

  it("stays on the ad when that is what the user chose to see", async () => {
    const pending = deferred<CvDetails>();
    uploadCvMock.mockReturnValue(pending.promise);
    createPostingMock.mockResolvedValue(savedAd());
    const { fileInput } = await renderApp();
    await userEvent.upload(fileInput, pdfFile());
    await pasteAndRead(AD);
    await adTitle();
    await userEvent.click(views().getByRole("button", { name: "Job ad" }));

    pending.resolve(cvResponse("Jane Doe"));

    await screen.findByText("Jane Doe");
    expect(viewOnScreen()).toBe("Job ad");
  });

  it("shows why an ad was refused, even when there is a CV to look at", async () => {
    getCurrentCvMock.mockResolvedValue(cvResponse("Jane Doe"));
    createPostingMock.mockRejectedValue(new ApiError(422, "This text is too short to be a job ad."));
    await renderApp();

    await pasteAndRead("Too short");

    expect(await screen.findByRole("alert")).toHaveTextContent("This text is too short to be a job ad.");
    expect(viewOnScreen()).toBe("Job ad");
  });

  it("shows the report of the next ad after a refused one", async () => {
    getCurrentCvMock.mockResolvedValue(cvResponse("Jane Doe"));
    createPostingMock.mockRejectedValueOnce(new ApiError(422, "This text is too short to be a job ad."));
    createPostingMock.mockResolvedValue(savedAd());
    await renderApp();
    await pasteAndRead("Too short");
    await screen.findByRole("alert");

    await userEvent.clear(adBox());
    await pasteAndRead(AD);

    await screen.findByText("72");
    expect(viewOnScreen()).toBe("Report");
  });

  it("comes back to each view where it was left", async () => {
    uploadCvMock.mockResolvedValue(cvResponse("Jane Doe"));
    createPostingMock.mockResolvedValue(savedAd());
    const { fileInput } = await renderApp();
    await pasteAndRead(AD);
    await adTitle();
    await userEvent.upload(fileInput, pdfFile());
    await screen.findByText("72");

    scrollTo(300);
    await userEvent.click(views().getByRole("button", { name: "Your CV" }));
    expect(viewOnScreen()).toBe("Your CV");
    expect(window.scrollTo).toHaveBeenLastCalledWith(0, 0);

    scrollTo(120);
    await userEvent.click(views().getByRole("button", { name: "Report" }));
    expect(viewOnScreen()).toBe("Report");
    expect(window.scrollTo).toHaveBeenLastCalledWith(0, 300);
  });
});

describe("the link to the legal notice, online", () => {
  beforeEach(() => {
    vi.stubEnv("VITE_ONLINE", "true");
    createPostingMock.mockResolvedValue(savedAd());
    uploadCvMock.mockResolvedValue(cvResponse("Jane Doe"));
  });

  afterEach(() => {
    vi.unstubAllEnvs();
  });

  /** Below what a side shows. The sentence about the texts has the link too, but App.css hides it beside a CV. */
  function isAtTheEndOf(side: "job" | "cv"): boolean {
    return document.querySelector(`.side-${side} > a:last-child`)?.getAttribute("href") === "/legal.html";
  }

  it("is only in the sentence about the texts on the home page", async () => {
    await renderApp();

    expect(screen.getAllByRole("link", { name: /^Privacy and legal notice/ })).toHaveLength(1);
    expect(isAtTheEndOf("job")).toBe(false);
    expect(isAtTheEndOf("cv")).toBe(false);
  });

  it("is at the end of an ad, and at the end of the CV as soon as there is one", async () => {
    const { fileInput } = await renderApp();
    await pasteAndRead(AD);
    await adTitle();

    expect(isAtTheEndOf("job")).toBe(true);
    // Without a CV, that side still has the sentence.
    expect(isAtTheEndOf("cv")).toBe(false);

    await userEvent.upload(fileInput, pdfFile());
    await screen.findByText("72");

    expect(isAtTheEndOf("job")).toBe(true);
    expect(isAtTheEndOf("cv")).toBe(true);
  });

  it("is at the end of both sides when a CV is opened without an ad", async () => {
    getCurrentCvMock.mockResolvedValue(cvResponse("Jane Doe"));
    await renderApp();
    const seeIt = await screen.findByRole("button", { name: "See it" });
    // Somebody who comes back: the CV is known but not shown, so the sentence is still there.
    expect(isAtTheEndOf("cv")).toBe(false);

    await userEvent.click(seeIt);

    expect(isAtTheEndOf("job")).toBe(true);
    expect(isAtTheEndOf("cv")).toBe(true);
  });
});
