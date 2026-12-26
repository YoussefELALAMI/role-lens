import { describe, expect, it } from "vitest";
import type { ExtractedPosting, Requirement, RequirementType } from "./api/postings";
import { markAd, markCv, type Line } from "./marks";

const required = (type: RequirementType, text: string): Requirement => ({ id: "", type, text });
const skill = (name: string, quote: string) => ({ name, quote });

function posting(mustHaves: Requirement[], niceToHaves: Requirement[] = []): ExtractedPosting {
  return {
    title: null,
    company: null,
    language: null,
    location: null,
    remote: null,
    mustHaves,
    niceToHaves,
    yearsRequired: null,
    languagesRequired: [],
  };
}

/** "- [Java] and Git": the line, with the marked words between brackets. */
function written({ parts }: Line): string {
  return parts.map(({ text, note }) => (note ? `[${text}]` : text)).join("");
}

/** "required: technology, language" for each note of a line. */
function margin({ notes }: Line): string[] {
  return notes.map(({ kind, labels }) => `${kind}: ${labels.join(", ")}`);
}

describe("markAd", () => {
  it("marks the words of each requirement, with one note for the line", () => {
    const { lines, unplaced } = markAd(
      "What you bring\n- Java 17, Spring Boot and fluent English",
      posting([
        required("technology", "Java 17"),
        required("technology", "Spring Boot"),
        required("language", "fluent English"),
      ]),
    );

    expect(lines.map(written)).toEqual(["What you bring", "- [Java 17], [Spring Boot] and [fluent English]"]);
    expect(lines.map(margin)).toEqual([[], ["required: technology, language"]]);
    expect(unplaced).toEqual([]);
  });

  it("keeps what is only a plus in a note of its own", () => {
    const { lines } = markAd(
      "Java is required, Kafka is a plus",
      posting([required("technology", "Java")], [required("technology", "Kafka")]),
    );

    expect(lines.map(written)).toEqual(["[Java] is required, [Kafka] is a plus"]);
    expect(margin(lines[0])).toEqual(["required: technology", "plus: technology"]);
  });

  it("ignores case and accents, which the ad and the model don't always share", () => {
    const { lines } = markAd("Maîtrise de l'ANGLAIS exigée", posting([required("language", "Maitrise de l'anglais")]));

    expect(lines.map(written)).toEqual(["[Maîtrise de l'ANGLAIS] exigée"]);
  });

  it("does not take a part of a word for the word", () => {
    const { lines } = markAd("JavaScript, C and C++", posting([required("technology", "C"), required("technology", "Java")]));

    expect(lines.map(written)).toEqual(["JavaScript, [C] and C++"]);
  });

  it("marks words that the ad gives several times near the other requirements", () => {
    const { lines } = markAd(
      "Java Developer\nOur Java team is in Lyon.\n\nProfile\n- 3 years with Java\n- PostgreSQL\n\nWe love Java meetups",
      posting([required("technology", "Java"), required("technology", "PostgreSQL")]),
    );

    expect(lines.map(written).filter((line) => line.includes("["))).toEqual(["- 3 years with [Java]", "- [PostgreSQL]"]);
  });

  it("goes on with a mark after a line break, with the note on the first line only", () => {
    const { lines } = markAd("Experience of\n  distributed systems", posting([required("knowledge", "experience of distributed systems")]));

    expect(lines.map(written)).toEqual(["[Experience of]", "  [distributed systems]"]);
    expect(lines.map(margin)).toEqual([["required: knowledge"], []]);
    expect(lines[1].parts[1].note).toBe(lines[0].notes[0]);
  });

  it("joins two requirements that share words", () => {
    const { lines } = markAd(
      "5 years of Java",
      posting([required("experience", "5 years of Java"), required("technology", "Java")]),
    );

    expect(lines.map(written)).toEqual(["[5 years of Java]"]);
    expect(margin(lines[0])).toEqual(["required: experience, technology"]);
  });

  it("keeps a plus visible inside a longer requirement", () => {
    const { lines } = markAd(
      "English, and French too",
      posting([required("language", "English, and French too")], [required("language", "French")]),
    );

    expect(lines.map(written)).toEqual(["[English, and ][French] [too]"]);
  });

  it("hands back a requirement that is not word for word in the ad, instead of guessing a line", () => {
    const { lines, unplaced } = markAd("Git, Docker and Kubernetes", posting([required("knowledge", "mastery of Kubernetes")]));

    expect(lines.map(written)).toEqual(["Git, Docker and Kubernetes"]);
    expect(unplaced.map(written)).toEqual(["[mastery of Kubernetes]"]);
    expect(margin(unplaced[0])).toEqual(["required: knowledge"]);
  });

  it("gives the bare text while the ad is being read", () => {
    const { lines } = markAd("Java Developer\r\n\r\nLyon\r\n\r\n", null);

    expect(lines.map(written)).toEqual(["Java Developer", "", "Lyon"]);
    expect(lines.flatMap(margin)).toEqual([]);
  });
});

describe("markCv", () => {
  it("marks each skill inside the words that prove it, and names it in the margin", () => {
    const { lines } = markCv("Jane Doe\n- Tests with JUnit and Mockito\nParis", [
      skill("Mockito", "Tests with JUnit and Mockito"),
      skill("JUnit", "Tests with JUnit and Mockito"),
    ]);

    expect(lines.map(written)).toEqual(["Jane Doe", "- Tests with [JUnit] and [Mockito]", "Paris"]);
    // In the order of the line, not of the profile.
    expect(lines.map(margin)).toEqual([[], ["skill: JUnit, Mockito"], []]);
  });

  it("marks the whole quote when it proves the skill in other words", () => {
    const { lines } = markCv("- Deployed to Amazon Web Services", [skill("AWS", "Deployed to Amazon Web Services")]);

    expect(lines.map(written)).toEqual(["- [Deployed to Amazon Web Services]"]);
  });

  it("uses the line of the quote, not the first one that has the name", () => {
    const { lines } = markCv("Java developer\nBuilt an API in Java", [skill("Java", "Built an API in Java")]);

    expect(lines.map(written)).toEqual(["Java developer", "Built an API in [Java]"]);
  });

  it("finds a quote that runs over a line break of the PDF", () => {
    const { lines } = markCv("- REST APIs, used by\r\n  forty garages, with Kafka", [
      skill("Kafka", "REST APIs, used by forty garages, with Kafka"),
    ]);

    expect(lines.map(written)).toEqual(["- REST APIs, used by", "  forty garages, with [Kafka]"]);
  });

  it("hands back a skill whose quote is not in the text", () => {
    const { lines, unplaced } = markCv("Jane Doe", [skill("Erlang", "Ten years of Erlang"), skill("Java", " ")]);

    expect(lines.map(written)).toEqual(["Jane Doe"]);
    expect(unplaced.map(margin)).toEqual([["skill: Erlang"], ["skill: Java"]]);
  });

  it("keeps the spaces and the blank lines, because they are part of what an ATS gets", () => {
    const { lines } = markCv("Skills\n\n  Java,  Git\n\n\n", []);

    expect(lines.map(written)).toEqual(["Skills", "", "  Java,  Git"]);
  });
});
