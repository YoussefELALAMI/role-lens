import { render, screen } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { beforeEach, describe, expect, it, vi } from "vitest";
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
    expect(screen.getAllByRole("button").map((button) => button.textContent)).toEqual(["JUnit", "Mockito", "Kafka"]);
    expect(screen.getByRole("status")).toHaveTextContent("What was found");
  });

  it("picks out every mark of a note", async () => {
    show("Kafka producers\nTests of Kafka and Java", [
      { name: "Kafka", quote: "Kafka producers" },
      { name: "Java", quote: "Tests of Kafka and Java" },
    ]);

    await userEvent.click(note("Kafka"));

    expect(note("Kafka")).toHaveAttribute("aria-pressed", "true");
    const marks = screen.getAllByText("Kafka", { selector: "mark" });
    expect(marks).toHaveLength(2);
    for (const mark of marks) expect(mark).toHaveClass("is-selected");
    expect(screen.getByText("Java", { selector: "mark" })).not.toHaveClass("is-selected");
  });

  it("picks out the note of a mark, one at a time", async () => {
    show();
    await userEvent.click(note("JUnit"));

    await userEvent.click(screen.getByText("Kafka", { selector: "mark" }));

    expect(note("Kafka")).toHaveAttribute("aria-pressed", "true");
    expect(note("JUnit")).toHaveAttribute("aria-pressed", "false");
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

describe("MarkedText with chosen lines", () => {
  const marked = markCv(TEXT, SKILLS);

  /** Shows the text, and gives a way to choose other lines, as the report does. */
  function showLines(...chosen: number[]) {
    const view = (chosenLines: number[]) => (
      <>
        <button type="button">In the report</button>
        <MarkedText {...marked} summary="What was found" chosenLines={chosenLines} />
      </>
    );
    const { container, rerender } = render(view(chosen));
    return {
      choose: (...lines: number[]) => rerender(view(lines)),
      chosen: () => [...container.querySelectorAll(".is-chosen")].map((row) => row.querySelector(".line")!.textContent),
    };
  }

  const scrollIntoView = vi.mocked(Element.prototype.scrollIntoView);

  beforeEach(() => {
    scrollIntoView.mockClear();
  });

  it("picks them out and brings the first one on screen, each time they are chosen", () => {
    const { choose, chosen } = showLines(1, 2);

    expect(chosen()).toEqual(["Jane Doe", "Tests with JUnit and Mockito"]);
    expect(scrollIntoView).toHaveBeenCalledTimes(1);
    expect(scrollIntoView.mock.contexts[0]).toHaveTextContent("Jane Doe");

    // The same lines again: the reader may have scrolled away in the meantime.
    choose(1, 2);
    expect(scrollIntoView).toHaveBeenCalledTimes(2);

    choose(4);
    expect(chosen()).toEqual(["Kafka producers"]);
  });

  it("does not move when nothing is chosen", () => {
    const { chosen } = showLines();

    expect(chosen()).toEqual([]);
    expect(scrollIntoView).not.toHaveBeenCalled();
  });

  it("picks out one thing at a time, the last one chosen", async () => {
    const { choose, chosen } = showLines(1);

    await userEvent.click(note("Kafka"));
    expect(chosen()).toEqual([]);
    expect(note("Kafka")).toHaveAttribute("aria-pressed", "true");

    choose(2);
    expect(chosen()).toEqual(["Tests with JUnit and Mockito"]);
    expect(note("Kafka")).toHaveAttribute("aria-pressed", "false");
  });

  it("lets go with Escape", async () => {
    const { chosen } = showLines(1);

    await userEvent.keyboard("{Escape}");

    expect(chosen()).toEqual([]);
  });

  it("keeps them among the marked lines, even when they have no mark", async () => {
    const { chosen } = showLines(1);

    await userEvent.click(screen.getByRole("checkbox", { name: "Show only marked lines" }));

    expect(chosen()).toEqual(["Jane Doe"]);
  });

  it("takes the keyboard there when the button that was clicked is gone, and leaves it otherwise", () => {
    const { choose } = showLines(1);
    expect(screen.getByText("Jane Doe").parentElement).toHaveFocus();

    // On a wide screen the report stays beside the CV. jsdom has no layout: say that its button is on screen.
    const button = screen.getByRole("button", { name: "In the report" });
    button.getClientRects = () => [new DOMRect(0, 0, 10, 10)] as unknown as DOMRectList;
    button.focus();
    choose(4);
    expect(button).toHaveFocus();
  });
});
