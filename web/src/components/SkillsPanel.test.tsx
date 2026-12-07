import { render, screen } from "@testing-library/react";
import { describe, expect, it } from "vitest";
import type { CvProfile } from "../api/cvService";
import SkillsPanel from "./SkillsPanel";

function profileWith(skills: CvProfile["skills"]): CvProfile {
  return { experience: [], education: [], skills, languages: [] };
}

describe("SkillsPanel", () => {
  it("shows each skill with the CV line that proves it", () => {
    render(
      <SkillsPanel
        profile={profileWith([
          { name: "Java", quote: "Test automation in Java" },
          { name: "Kafka", quote: "Kafka producers and consumers" },
        ])}
      />,
    );

    const items = screen.getAllByRole("listitem");
    expect(items).toHaveLength(2);
    expect(items[0]).toHaveTextContent("Java");
    expect(items[0]).toHaveTextContent("Test automation in Java");
    expect(items[1]).toHaveTextContent("Kafka producers and consumers");
  });

  it("says so when no skill is backed by the CV", () => {
    render(<SkillsPanel profile={profileWith([])} />);

    expect(screen.getByText("No skill with a line of your CV to back it.")).toBeInTheDocument();
    expect(screen.queryByRole("listitem")).toBeNull();
  });

  it("says the skills could not be read when there is no profile", () => {
    render(<SkillsPanel profile={null} />);

    expect(screen.getByText(/could not be read this time/)).toBeInTheDocument();
  });

  it("shows a quote that looks like HTML as plain text", () => {
    const { container } = render(
      <SkillsPanel profile={profileWith([{ name: "XSS", quote: "<img src=x onerror=alert(1)>" }])} />,
    );

    expect(container.querySelector("img")).toBeNull();
    expect(screen.getByText("<img src=x onerror=alert(1)>")).toBeInTheDocument();
  });
});
