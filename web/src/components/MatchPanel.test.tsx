import { render, screen, within } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import type { ComponentProps } from "react";
import { describe, expect, it, vi } from "vitest";
import type { MatchedRequirement, MatchResult } from "../api/matches";
import MatchPanel from "./MatchPanel";

function requirement(id: string, overrides: Partial<MatchedRequirement> = {}): MatchedRequirement {
  return {
    id,
    type: "technology",
    text: "Java",
    status: "covered",
    weight: 1.5,
    cvQuote: null,
    reason: "The CV names it.",
    ...overrides,
  };
}

const JAVA = requirement("R1", { text: "Java", cvQuote: "Order service in Java and Spring Boot" });
const KAFKA = requirement("R2", {
  text: "Kafka in production",
  status: "partial",
  cvQuote: "Consumers for RabbitMQ",
  reason: "The CV shows RabbitMQ, which does a similar job.",
});
const TERRAFORM = requirement("R3", { text: "Terraform", status: "missing", reason: "The CV doesn't mention it." });
const YEARS = requirement("R4", {
  type: "experience",
  text: "10 years of backend development",
  status: "knock_out",
  reason: "The jobs in the CV add up to 3 years. The ad asks for 10 years.",
});
const PERMIT = requirement("R5", {
  type: "authorization",
  text: "The right to work in France",
  status: "to_check",
  reason: "A CV can't show this. Check it before you apply.",
});
const GO = requirement("N1", { text: "Go", status: "missing", reason: "The CV doesn't mention it." });
const LOCATION = { rule: "location", ok: null, note: "The job is in Nantes." } as const;

function result(requirements: MatchedRequirement[], overrides: Partial<MatchResult> = {}): MatchResult {
  return { requirements, knockouts: [], fitScore: 72, ...overrides };
}

type Props = ComponentProps<typeof MatchPanel>;

function show(match: MatchResult | null, overrides: Partial<Props> = {}) {
  const onRetry = vi.fn();
  const onShowQuote = vi.fn();
  render(
    <MatchPanel
      match={match}
      error={null}
      onRetry={onRetry}
      isReadingCv={false}
      language="en"
      onShowQuote={onShowQuote}
      {...overrides}
    />,
  );
  return { onRetry, onShowQuote };
}

/** The lines at the top: the score, or what is not met, then the facts. */
function verdict(): (string | null)[] {
  return [...screen.getByRole("status").querySelectorAll("p")].map((line) => line.textContent);
}

/** "Missing 2: Terraform, Go" for each part of the report. */
function groups(): string[] {
  return screen.getAllByRole("heading", { level: 3 }).map((title) => {
    const items = within(title.parentElement!).getAllByRole("listitem");
    return `${title.textContent}: ${items.map((item) => item.querySelector("p")!.textContent).join(", ")}`;
  });
}

/** What the report says of one thing that the ad asks for. */
function itemOf(text: string) {
  return within(screen.getByText(text).closest("li")!);
}

describe("MatchPanel", () => {
  it("starts with the score, then goes from what is missing to what is covered", () => {
    show(result([JAVA, KAFKA, TERRAFORM, GO], { knockouts: [LOCATION] }));

    expect(verdict()).toEqual(["72 of 100", "1 must-have is missing. 1 is only partly covered."]);
    expect(groups()).toEqual([
      "Missing 1: Terraform",
      "Partly covered 1: Kafka in production",
      "Covered 1: Java",
      "A plus 1: Go",
      "Check yourself 1: The job is in Nantes.",
    ]);
  });

  it("shows the line of the CV under what it proves, and says why in the margin", async () => {
    const { onShowQuote } = show(result([KAFKA]));

    const kafka = itemOf("Kafka in production");
    expect(kafka.getByText("The CV shows RabbitMQ, which does a similar job.")).toBeInTheDocument();

    await userEvent.click(kafka.getByRole("button", { name: "Show in your CV: Consumers for RabbitMQ" }));
    expect(onShowQuote).toHaveBeenCalledWith("Consumers for RabbitMQ");
  });

  it("explains nothing when the line of the CV has the very words of the ad", () => {
    show(result([JAVA, requirement("R2", { text: "Agile methods", cvQuote: "Scrum team of eight", reason: "Scrum is one." })]));

    expect(itemOf("Java").queryByText("The CV names it.")).not.toBeInTheDocument();
    expect(itemOf("Agile methods").getByText("Scrum is one.")).toBeInTheDocument();
  });

  it("gives the status of a plus in words", () => {
    show(result([JAVA, GO, requirement("N2", { text: "Docker", cvQuote: "Docker and Helm" })]));

    expect(itemOf("Go").getByText("Missing.")).toBeInTheDocument();
    expect(itemOf("Docker").getByText("Covered.")).toBeInTheDocument();
  });

  it("puts a condition that is not met before the score", () => {
    show(result([JAVA, YEARS], { fitScore: 45, knockouts: [{ rule: "years", ok: false, note: YEARS.reason }] }));

    expect(verdict()).toEqual(["1 condition is not met", "Without it, your CV scores 45 of 100."]);
    expect(groups()[0]).toBe("Not met 1: 10 years of backend development");
    expect(screen.getByText(YEARS.reason)).toBeInTheDocument();
  });

  it("leaves to the user what a CV can't show", () => {
    show(result([JAVA, PERMIT], { knockouts: [{ rule: "authorization", ok: null, note: PERMIT.reason }, LOCATION] }));

    expect(groups().at(-1)).toBe("Check yourself 2: The right to work in France, The job is in Nantes.");
    expect(screen.getByText(PERMIT.reason)).toBeInTheDocument();
  });

  it.each([
    ["Every must-have is covered.", [JAVA, GO]],
    ["No must-have is missing. 2 are only partly covered.", [KAFKA, { ...KAFKA, id: "R6" }]],
    ["2 must-haves are missing.", [TERRAFORM, { ...TERRAFORM, id: "R6" }]],
    ["No must-have is missing. 1 is for you to check.", [JAVA, PERMIT]],
    ["This ad requires nothing that a CV can show.", [GO]],
    ["Without them, your CV scores 72 of 100.", [YEARS, { ...YEARS, id: "R6" }]],
  ])("sums it up in words: %s", (words, requirements) => {
    show(result(requirements));

    expect(verdict().at(-1)).toBe(words);
  });

  it("gives no score when nothing could be scored", () => {
    show(result([PERMIT], { fitScore: null }));

    expect(verdict()).toEqual(["No must-have is missing. 1 is for you to check."]);
    expect(screen.queryByText(/score/i)).not.toBeInTheDocument();
  });

  it("keeps the ad's language on its words", () => {
    show(result([requirement("R1", { text: "Anglais courant", cvQuote: "English (C1)" })]), { language: "fr" });

    expect(screen.getByText("Anglais courant")).toHaveAttribute("lang", "fr");
  });

  it("says that it is comparing, then says the result in the same place", () => {
    const { rerender } = render(
      <MatchPanel match={null} error={null} onRetry={vi.fn()} isReadingCv={false} language={null} onShowQuote={vi.fn()} />,
    );
    const status = screen.getByRole("status");
    expect(status).toHaveTextContent("Comparing the ad with your CV. This usually takes a few seconds.");

    rerender(
      <MatchPanel match={result([JAVA])} error={null} onRetry={vi.fn()} isReadingCv={false} language={null} onShowQuote={vi.fn()} />,
    );
    // A screen reader only says what changes inside an element that was already there.
    expect(screen.getByRole("status")).toBe(status);
    expect(status).toHaveTextContent("72 of 100");
  });

  it("waits for the CV that is being read, instead of showing the report of the last one", () => {
    show(result([JAVA]), { isReadingCv: true });

    expect(screen.getByRole("status")).toHaveTextContent("Reading your CV first. The report comes right after.");
    expect(screen.queryByText("Java")).not.toBeInTheDocument();
  });

  it("says why there is no report, and can try again", async () => {
    const { onRetry } = show(null, { error: "The ad could not be compared." });

    expect(screen.getByRole("alert")).toHaveTextContent("The ad could not be compared.");
    expect(screen.getByRole("status")).toBeEmptyDOMElement();

    await userEvent.click(screen.getByRole("button", { name: "Try again" }));
    expect(onRetry).toHaveBeenCalledTimes(1);
  });
});
