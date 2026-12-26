import { render, screen, waitFor, within } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import App from "./App";
import { MAX_CV_SIZE_BYTES, uploadCv, type CvUploadResponse } from "./api/cvService";
import { ApiError } from "./api/httpClient";
import {
  createPosting,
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
}));
vi.mock("./api/postings", async (importOriginal) => ({
  ...(await importOriginal<typeof import("./api/postings")>()),
  listPostings: vi.fn(),
  createPosting: vi.fn(),
}));

const uploadCvMock = vi.mocked(uploadCv);
const listPostingsMock = vi.mocked(listPostings);
const createPostingMock = vi.mocked(createPosting);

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

function cvResponse(rawText: string): CvUploadResponse {
  return { id: "cv-1", rawText, atsView: null, atsFindings: [], profile: null };
}

function pdfFile(name = "jane-cv.pdf"): File {
  return new File(["%PDF-1.4"], name, { type: "application/pdf" });
}

/** Renders the app and waits for the first load of saved ads to finish. */
async function renderApp() {
  const view = render(<App />);
  await waitFor(() => expect(listPostingsMock).toHaveBeenCalled());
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
    await adTitle();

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
    expect(savedList().getAllByRole("listitem")).toHaveLength(2);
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
    const pending = deferred<CvUploadResponse>();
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

  it("removes the previous CV when the next upload fails, so a stale result is never shown", async () => {
    uploadCvMock.mockResolvedValueOnce(cvResponse("First CV text"));
    const { fileInput } = await renderApp();
    await userEvent.upload(fileInput, pdfFile("first.pdf"));
    expect(await screen.findByText("First CV text")).toBeInTheDocument();

    uploadCvMock.mockRejectedValueOnce(new ApiError(400, "Invalid PDF file"));
    await userEvent.upload(fileInput, pdfFile("second.pdf"));

    expect(await screen.findByRole("alert")).toHaveTextContent("could not be opened as a PDF");
    expect(screen.queryByText("First CV text")).not.toBeInTheDocument();
    expect(screen.queryByText("first.pdf")).not.toBeInTheDocument();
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
    const pending = deferred<CvUploadResponse>();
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
    const next = savedAd({ title: "Data Engineer" });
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

describe("small screens, where one side shows at a time", () => {
  /** The side on screen, from the two buttons that switch between them. */
  function sideOnScreen(): string | null | undefined {
    const buttons = within(screen.getByRole("navigation", { name: "Show" })).getAllByRole("button");
    return buttons.find((button) => button.getAttribute("aria-pressed") === "true")?.textContent;
  }

  function scrollTo(y: number) {
    vi.stubGlobal("scrollY", y);
  }

  afterEach(() => {
    vi.unstubAllGlobals();
  });

  it("shows both sides on the home page, so there is nothing to switch", async () => {
    await renderApp();

    expect(screen.queryByRole("navigation")).not.toBeInTheDocument();
  });

  it("goes to the CV when it is the only thing to read", async () => {
    uploadCvMock.mockResolvedValue(cvResponse("Jane Doe"));
    const { fileInput } = await renderApp();

    await userEvent.upload(fileInput, pdfFile());

    await screen.findByText("Jane Doe");
    expect(sideOnScreen()).toBe("Your CV");
  });

  it("doesn't take away the ad that is being read when the CV is ready", async () => {
    const pending = deferred<CvUploadResponse>();
    uploadCvMock.mockReturnValue(pending.promise);
    createPostingMock.mockResolvedValue(savedAd());
    const { fileInput } = await renderApp();
    await userEvent.upload(fileInput, pdfFile());
    await pasteAndRead(AD);
    await adTitle();

    pending.resolve(cvResponse("Jane Doe"));

    await screen.findByText("Jane Doe");
    expect(sideOnScreen()).toBe("Job ad");
  });

  it("comes back to each side where it was left", async () => {
    uploadCvMock.mockResolvedValue(cvResponse("Jane Doe"));
    createPostingMock.mockResolvedValue(savedAd());
    const { fileInput } = await renderApp();
    await pasteAndRead(AD);
    await adTitle();
    await userEvent.upload(fileInput, pdfFile());

    scrollTo(300);
    await userEvent.click(screen.getByRole("button", { name: "Your CV" }));
    expect(sideOnScreen()).toBe("Your CV");
    expect(window.scrollTo).toHaveBeenLastCalledWith(0, 0);

    scrollTo(120);
    await userEvent.click(screen.getByRole("button", { name: "Job ad" }));
    expect(sideOnScreen()).toBe("Job ad");
    expect(window.scrollTo).toHaveBeenLastCalledWith(0, 300);
  });
});
