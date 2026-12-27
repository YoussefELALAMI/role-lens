import { render, screen } from "@testing-library/react";
import { describe, expect, it } from "vitest";
import type { CvProfile } from "../api/cvService";
import CvPanel from "./CvPanel";

type Skills = CvProfile["skills"];

const CV = "Jane Doe\nTest automation in Java\nParis\nKafka producers and consumers";
const SKILLS: Skills = [
  { name: "Java", quote: "Test automation in Java" },
  { name: "Kafka", quote: "Kafka producers and consumers" },
];

function show(rawText: string, skills: Skills | null, proof?: { quote: string }) {
  const profile = skills && { experience: [], education: [], skills, languages: [] };
  return render(<CvPanel rawText={rawText} profile={profile} proof={proof} />);
}

function notes(): (string | null)[] {
  return screen.queryAllByRole("button").map((note) => note.textContent);
}

describe("CvPanel", () => {
  it("shows the text of the CV, with each skill beside the line that proves it", () => {
    show(CV, SKILLS);

    expect(screen.getByRole("status")).toHaveTextContent("2 skills found");
    expect(notes()).toEqual(["Java", "Kafka"]);
    expect(screen.getByText("Paris")).toBeInTheDocument();
  });

  it("uses the singular for a single skill", () => {
    show(CV, SKILLS.slice(0, 1));

    expect(screen.getByRole("status")).toHaveTextContent("1 skill found");
  });

  it("says the skills could not be read, and still shows what an ATS sees", () => {
    show("Jane Doe", null);

    expect(screen.getByRole("status")).toHaveTextContent("could not be read this time");
    expect(screen.getByText(/What an ATS sees/)).toBeInTheDocument();
    expect(screen.getByText("Jane Doe")).toBeInTheDocument();
    expect(notes()).toEqual([]);
  });

  it("says so when the CV shows no skill", () => {
    show("Jane Doe", []);

    expect(screen.getByRole("status")).toHaveTextContent("No skill found.");
    expect(screen.getByText("Jane Doe")).toBeInTheDocument();
  });

  it("picks out the line that the report asks for", () => {
    const { container } = show(CV, SKILLS, { quote: "Kafka producers and consumers" });

    const chosen = [...container.querySelectorAll(".is-chosen .line")].map((line) => line.textContent);
    expect(chosen).toEqual(["Kafka producers and consumers"]);
  });

  it.each([
    ["Jane Doe\nBackend Engineer\nJava Spring PostgreSQL", "3 lines and 7 words"],
    ["Jane", "1 line and 1 word"],
    ["one   two\n\nthree\tfour\n\n", "3 lines and 4 words"],
  ])("counts the lines and the words an ATS gets (%j)", (rawText, counts) => {
    show(rawText, null);

    expect(screen.getByText(/What an ATS sees/)).toHaveTextContent(`the plain text of your PDF, ${counts}.`);
  });
});
