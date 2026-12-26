import { render, screen, within } from "@testing-library/react";
import { describe, expect, it } from "vitest";
import type { ExtractedPosting } from "../api/postings";
import PostingPanel from "./PostingPanel";

function postingWith(overrides: Partial<ExtractedPosting> = {}): ExtractedPosting {
  return {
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
}

function show(posting: ExtractedPosting | null) {
  return render(<PostingPanel title="Backend Engineer" company="Acme" posting={posting} />);
}

/** The value shown next to a label such as "Place". */
function fact(label: string): HTMLElement {
  return screen.getByText(label).nextElementSibling as HTMLElement;
}

describe("PostingPanel", () => {
  it("separates what is required from what is a plus", () => {
    show(postingWith());

    const required = within(screen.getByRole("list", { name: "Required" })).getAllByRole("listitem");
    expect(required.map((item) => item.textContent)).toEqual(["at least 3 years with Java", "Kafka"]);
    const plus = within(screen.getByRole("list", { name: "A plus" })).getAllByRole("listitem");
    expect(plus.map((item) => item.textContent)).toEqual(["Docker"]);
  });

  it("shows the job, the place, the remote policy, the years and the languages", () => {
    show(postingWith());

    expect(screen.getByText("Backend Engineer · Acme")).toBeInTheDocument();
    expect(fact("Place")).toHaveTextContent("Lyon");
    expect(fact("Remote work")).toHaveTextContent("Some days remote");
    expect(fact("Years of experience")).toHaveTextContent("3 or more");
    expect(fact("Required languages")).toHaveTextContent("English, French");
  });

  it("says when the ad does not give a fact, instead of guessing", () => {
    show(postingWith({ location: null, remote: null, yearsRequired: null, languagesRequired: [] }));

    expect(fact("Place")).toHaveTextContent("Not found in the ad");
    expect(fact("Remote work")).toHaveTextContent("Not found in the ad");
    // The ad may still ask for "solid experience", or count a language as a plus.
    expect(fact("Years of experience")).toHaveTextContent("No number given");
    expect(fact("Required languages")).toHaveTextContent("None named");
  });

  it.each([
    [0, "None needed"],
    [1, "1 or more"],
    [5, "5 or more"],
  ])("words %i years of experience as %s", (years, words) => {
    show(postingWith({ yearsRequired: years }));

    expect(fact("Years of experience")).toHaveTextContent(words);
  });

  it("says so when a list is empty", () => {
    show(postingWith({ mustHaves: [], niceToHaves: [] }));

    expect(screen.queryByRole("list")).toBeNull();
    expect(screen.getByText("Nothing that a CV can show.")).toBeInTheDocument();
    expect(screen.getByText("Nothing marked as a plus.")).toBeInTheDocument();
  });

  it("keeps the ad's language on the quoted requirements", () => {
    show(postingWith({ language: "fr" }));

    expect(screen.getByRole("list", { name: "Required" })).toHaveAttribute("lang", "fr");
  });

  it("says the ad is saved but could not be read when there is no reading", () => {
    show(null);

    expect(screen.getByText(/could not be read this time/)).toBeInTheDocument();
    expect(screen.queryByRole("list")).toBeNull();
  });

  it("shows a requirement that looks like HTML as plain text", () => {
    const { container } = show(
      postingWith({ mustHaves: [{ id: "R1", type: "knowledge", text: "<img src=x onerror=alert(1)>" }] }),
    );

    expect(container.querySelector("img")).toBeNull();
    expect(screen.getByText("<img src=x onerror=alert(1)>")).toBeInTheDocument();
  });
});
