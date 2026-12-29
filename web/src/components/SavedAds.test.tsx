import { render, screen, within } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { useState, type ComponentProps } from "react";
import { afterEach, describe, expect, it, vi } from "vitest";
import { ApiError } from "../api/httpClient";
import type { PostingResponse } from "../api/postings";
import SavedAds from "./SavedAds";

const ADS: PostingResponse[] = [
  { id: "1", title: "Backend Engineer", company: "Acme", createdAt: "2026-11-05T10:00:00Z" },
  { id: "2", title: null, company: null, createdAt: "2026-12-01T10:00:00Z" },
];

function show(overrides: Partial<ComponentProps<typeof SavedAds>> = {}) {
  const onOpen = vi.fn(() => Promise.resolve());
  const onDelete = vi.fn(() => Promise.resolve());
  render(
    <SavedAds
      postings={ADS}
      hasFailed={false}
      onRetry={vi.fn()}
      openId={null}
      onOpen={onOpen}
      onDelete={onDelete}
      {...overrides}
    />,
  );
  return { onOpen, onDelete };
}

function button(name: string): HTMLElement {
  return screen.getByRole("button", { name });
}

/** The row of the first ad. */
function row() {
  return within(screen.getAllByRole("listitem")[0]);
}

describe("a list with nothing in it", () => {
  afterEach(() => {
    vi.unstubAllEnvs();
  });

  it("says that the ads are kept", () => {
    show({ postings: [] });

    expect(screen.getByText("Nothing saved yet. Every ad you read is kept here.")).toBeInTheDocument();
  });

  it("says online that they are kept for a day only", () => {
    vi.stubEnv("VITE_ONLINE", "true");
    show({ postings: [] });

    expect(screen.getByText("Nothing saved yet. Every ad you read is kept here for a day.")).toBeInTheDocument();
  });
});

describe("opening a saved ad", () => {
  it("opens the one whose title is clicked", async () => {
    const { onOpen } = show();

    await userEvent.click(button("Backend Engineer"));

    expect(onOpen).toHaveBeenCalledExactlyOnceWith("1");
  });

  it("says which one is on screen", () => {
    show({ openId: "1" });

    expect(button("Backend Engineer")).toHaveAttribute("aria-current", "true");
    expect(row().getByText("open now")).toBeInTheDocument();
    expect(button("(untitled)")).not.toHaveAttribute("aria-current");
  });

  it("says that it is opening it", async () => {
    show({ onOpen: () => new Promise(() => {}) });

    await userEvent.click(button("Backend Engineer"));

    expect(row().getByText("opening…")).toBeInTheDocument();
  });

  it("says in its row why it could not be opened, until the next try", async () => {
    const refusal = "This job ad isn't saved here. Paste it again.";
    const onOpen = vi.fn(() => Promise.resolve()).mockRejectedValueOnce(new ApiError(404, refusal));
    show({ onOpen });

    await userEvent.click(button("Backend Engineer"));
    expect(row().getByRole("alert")).toHaveTextContent(refusal);

    await userEvent.click(button("Backend Engineer"));
    expect(screen.queryByRole("alert")).not.toBeInTheDocument();
  });
});

describe("deleting a saved ad", () => {
  it("has a trash can on each row, named after its ad", () => {
    show();

    expect(button("Delete Backend Engineer")).toBeInTheDocument();
    expect(button("Delete (untitled)")).toBeInTheDocument();
  });

  it("asks first, and deletes nothing until the answer", async () => {
    const { onDelete, onOpen } = show();

    await userEvent.click(button("Delete Backend Engineer"));

    const question = within(screen.getByRole("group", { name: "Delete Backend Engineer?" }));
    expect(question.getByText("Delete this ad and its report for good?")).toBeInTheDocument();
    // Enter right after the click must not delete anything.
    expect(button("Keep it")).toHaveFocus();
    expect(onDelete).not.toHaveBeenCalled();

    await userEvent.click(question.getByRole("button", { name: "Delete" }));
    expect(onDelete).toHaveBeenCalledExactlyOnceWith("1");
    expect(onOpen).not.toHaveBeenCalled();
  });

  it.each([
    ["Keep it", () => userEvent.click(button("Keep it"))],
    ["Escape", () => userEvent.keyboard("{Escape}")],
  ])("goes back with %s, and leaves the keyboard on the trash can", async (_, goBack) => {
    const { onDelete } = show();
    await userEvent.click(button("Delete Backend Engineer"));

    await goBack();

    expect(screen.queryByRole("group")).not.toBeInTheDocument();
    expect(button("Delete Backend Engineer")).toHaveFocus();
    expect(onDelete).not.toHaveBeenCalled();
  });

  it("asks about one ad at a time", async () => {
    show();
    await userEvent.click(button("Delete Backend Engineer"));

    await userEvent.click(button("Delete (untitled)"));

    expect(screen.getAllByRole("group").map((group) => group.getAttribute("aria-label"))).toEqual(["Delete (untitled)?"]);
  });

  it("takes the keyboard to the title of the list once the ad is gone", async () => {
    function Page() {
      const [postings, setPostings] = useState(ADS);
      return (
        <SavedAds
          postings={postings}
          hasFailed={false}
          onRetry={vi.fn()}
          openId={null}
          onOpen={vi.fn()}
          onDelete={async (id) => setPostings((all) => all.filter((ad) => ad.id !== id))}
        />
      );
    }
    render(<Page />);
    await userEvent.click(button("Delete Backend Engineer"));

    await userEvent.click(button("Delete"));

    expect(screen.queryByText("Backend Engineer")).not.toBeInTheDocument();
    expect(screen.getByRole("heading", { name: "Saved job ads 1" })).toHaveFocus();
  });

  it("keeps the ad and says so when it could not be deleted", async () => {
    show({ onDelete: () => Promise.reject(new ApiError(500, "An unexpected error occurred")) });
    await userEvent.click(button("Delete Backend Engineer"));

    await userEvent.click(button("Delete"));

    expect(row().getByRole("alert")).toHaveTextContent("This ad could not be deleted. Try again in a moment.");
    expect(button("Delete Backend Engineer")).toHaveFocus();
  });
});
