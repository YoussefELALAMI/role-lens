import { render, screen } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { describe, expect, it } from "vitest";
import { markCv } from "../marks";
import MarkedText from "./MarkedText";

const TEXT = "Jane Doe\nTests with JUnit and Mockito\n\nKafka producers";
const SKILLS = [
  { name: "JUnit", quote: "Tests with JUnit and Mockito" },
  { name: "Mockito", quote: "Tests with JUnit and Mockito" },
  { name: "Kafka", quote: "Kafka producers" },
];

function show(text = TEXT, skills = SKILLS) {
  const { container } = render(<MarkedText {...markCv(text, skills)} summary="What was found" language="en" />);
  const lines = () => [...container.querySelectorAll(".line")].map((line) => line.textContent);
  return { container, lines };
}

function note(name: string): HTMLElement {
  return screen.getByRole("button", { name });
}

describe("MarkedText", () => {
  it("shows the whole text, and names what was found beside its line", () => {
    const { lines } = show();

    expect(lines()).toEqual(["Jane Doe", "Tests with JUnit and Mockito", "", "Kafka producers"]);
    expect(screen.getByText("Kafka", { selector: "mark" })).toBeInTheDocument();
    expect(screen.getAllByRole("button").map((button) => button.textContent)).toEqual(["JUnit, Mockito", "Kafka"]);
    expect(screen.getByRole("status")).toHaveTextContent("What was found");
  });

  it("picks out the marks of a note", async () => {
    show();

    await userEvent.click(note("JUnit, Mockito"));

    expect(note("JUnit, Mockito")).toHaveAttribute("aria-pressed", "true");
    expect(screen.getByText("JUnit")).toHaveClass("is-selected");
    expect(screen.getByText("Mockito")).toHaveClass("is-selected");
    expect(screen.getByText("Kafka", { selector: "mark" })).not.toHaveClass("is-selected");
  });

  it("picks out the note of a mark, one at a time", async () => {
    show();
    await userEvent.click(note("JUnit, Mockito"));

    await userEvent.click(screen.getByText("Kafka", { selector: "mark" }));

    expect(note("Kafka")).toHaveAttribute("aria-pressed", "true");
    expect(note("JUnit, Mockito")).toHaveAttribute("aria-pressed", "false");
  });

  it("lets go on a second click, or with Escape", async () => {
    show();

    await userEvent.click(note("Kafka"));
    await userEvent.click(note("Kafka"));
    expect(note("Kafka")).toHaveAttribute("aria-pressed", "false");

    await userEvent.click(note("Kafka"));
    await userEvent.keyboard("{Escape}");
    expect(note("Kafka")).toHaveAttribute("aria-pressed", "false");
  });

  it("can show only the marked lines, then the whole text again", async () => {
    const { lines } = show();
    const onlyMarked = screen.getByRole("checkbox", { name: "Show only marked lines" });

    await userEvent.click(onlyMarked);
    expect(lines()).toEqual(["Tests with JUnit and Mockito", "Kafka producers"]);

    await userEvent.click(onlyMarked);
    expect(lines()).toHaveLength(4);
  });

  it("has nothing to filter when no line is marked", () => {
    show(TEXT, []);

    expect(screen.queryByRole("checkbox")).not.toBeInTheDocument();
  });

  it("shows after the text what is not word for word in it", () => {
    const { lines } = show("Jane Doe", [{ name: "Erlang", quote: "Ten years of Erlang" }]);

    expect(screen.getByText("Also found, but not in one piece in the text:")).toBeInTheDocument();
    expect(lines()).toEqual(["Jane Doe", "Ten years of Erlang"]);
    expect(note("Erlang")).toBeInTheDocument();
  });

  it("shows text that looks like HTML as plain text and never as markup", () => {
    const line = '<img src="x" onerror="alert(1)">';
    const { container, lines } = show(line, [{ name: "HTML", quote: "img src" }]);

    expect(container.querySelector("img")).toBeNull();
    expect(lines()).toEqual([line]);
  });

  it("says in which language the text is, so that it is read aloud the right way", () => {
    const { container } = show();

    for (const line of container.querySelectorAll(".line")) expect(line).toHaveAttribute("lang", "en");
  });
});
