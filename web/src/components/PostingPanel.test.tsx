import { render, screen, within } from "@testing-library/react";
import type { ReactNode } from "react";
import { describe, expect, it } from "vitest";
import type { ExtractedPosting } from "../api/postings";
import PostingPanel from "./PostingPanel";

const TEXT = "Backend Engineer\nAcme, Lyon\nAt least 3 years with Java\nKafka\nDocker is a plus";

function show(overrides: Partial<ExtractedPosting> = {}, report?: ReactNode) {
  const posting: ExtractedPosting = {
    title: "Backend Engineer",
    company: "Acme",
    language: "en",
    location: "Lyon",
    remote: "hybrid",
    mustHaves: [
      { id: "R1", type: "experience", text: "at least 3 years with Java" },
      { id: "R2", type: "technology", text: "Kafka" },
    ],
    niceToHaves: [{ id: "N1", type: "technology", text: "Docker" }],
    yearsRequired: 3,
    languagesRequired: ["English", "French"],
    ...overrides,
  };
  const { title, company } = posting;
  const details = { id: "1", title, company, createdAt: "2026-11-05T10:00:00Z", text: TEXT, posting };
  return render(<PostingPanel text={TEXT} details={details} report={report} />);
}

/** The texts of the list that comes right after an element. */
function listAfter(element: HTMLElement): (string | null)[] {
  const items = within(element.nextElementSibling as HTMLElement).getAllByRole("listitem");
  return items.map((item) => item.textContent);
}

function title(): HTMLElement {
  return screen.getByRole("heading", { level: 2 });
}

describe("PostingPanel", () => {
  it("says beside each line whether it is required or only a plus", () => {
    show();

    expect(screen.getAllByRole("button").map((note) => note.textContent)).toEqual([
      "Required experience",
      "Required technology",
      "A plus technology",
    ]);
    expect(screen.getByRole("status")).toHaveTextContent("2 required, 1 only a plus");
  });

  it("gives the facts of the ad under its title", () => {
    show();

    expect(title()).toHaveTextContent("Backend Engineer");
    expect(listAfter(title())).toEqual([
      "Acme",
      "Lyon",
      "some days remote",
      "3 years of experience or more",
      "English and French required",
    ]);
    expect(screen.queryByText("Not stated")).not.toBeInTheDocument();
  });

  it("says what the ad does not state, instead of guessing", () => {
    show({ company: null, location: null, remote: null, yearsRequired: null, languagesRequired: [] });

    expect(listAfter(screen.getByText("Not stated"))).toEqual([
      "company",
      "place",
      "remote work",
      "years of experience",
      "required language",
    ]);
  });

  it.each([
    [0, "no experience needed"],
    [1, "1 year of experience or more"],
    [5, "5 years of experience or more"],
  ])("words %i years as: %s", (years, words) => {
    show({ yearsRequired: years });

    expect(screen.getByText(words)).toBeInTheDocument();
  });

  it.each([
    [{ niceToHaves: [] }, "2 required, nothing marked as a plus"],
    [{ mustHaves: [] }, "Nothing required, 1 only a plus"],
    [{ mustHaves: [], niceToHaves: [] }, "It asks for nothing that a CV can show."],
  ])("says so when a list is empty (%o)", (overrides, words) => {
    show(overrides);

    expect(screen.getByRole("status").textContent).toBe(words);
  });

  it("keeps the ad's language on the words it quotes", () => {
    show({ language: "fr" });

    expect(title()).toHaveAttribute("lang", "fr");
    expect(screen.getByText("Acme, Lyon")).toHaveAttribute("lang", "fr");
  });

  it("says so when the ad has no title", () => {
    show({ title: null });

    expect(title()).toHaveTextContent("(untitled)");
  });

  it("shows the report in the place of the text, under the same title", () => {
    show({}, <p>The match report</p>);

    expect(title()).toHaveTextContent("Backend Engineer");
    expect(screen.getByText("The match report")).toBeVisible();
    expect(screen.getByText("Acme, Lyon")).not.toBeVisible();
  });

  it("shows the text at once while it is being read, without any note yet", () => {
    render(<PostingPanel text={TEXT} details={null} />);

    expect(title()).toHaveTextContent("Reading the job ad…");
    expect(screen.getByText("At least 3 years with Java")).toBeInTheDocument();
    expect(screen.getByRole("status")).toHaveTextContent("Looking for what it requires.");
    expect(screen.queryByRole("button")).not.toBeInTheDocument();
    expect(screen.queryByText("Not stated")).not.toBeInTheDocument();
  });
});
