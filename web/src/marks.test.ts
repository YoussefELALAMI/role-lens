import { describe, expect, it } from "vitest";
import type { ExtractedPosting, Requirement, RequirementType } from "./api/postings";
import { linesWith, markAd, markCv, says, type Line } from "./marks";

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
  it("marks each skill of a line, and names it in the margin", () => {
    const { lines } = markCv("Jane Doe\n- Tests with JUnit and Mockito\nParis", [
      skill("Mockito", "Tests with JUnit and Mockito"),
      skill("JUnit", "Tests with JUnit and Mockito"),
    ]);

    expect(lines.map(written)).toEqual(["Jane Doe", "- Tests with [JUnit] and [Mockito]", "Paris"]);
    // In the order of the line, not of the profile.
    expect(lines.map(margin)).toEqual([[], ["skill: JUnit", "skill: Mockito"], []]);
  });

  it("marks a skill everywhere the CV names it, with its name once, beside the line that shows it best", () => {
    const { lines } = markCv("JAVA developer\nBuilt an API in Java\nSkills: Java", [skill("Java", "Built an API in Java")]);

    expect(lines.map(written)).toEqual(["[JAVA] developer", "Built an API in [Java]", "Skills: [Java]"]);
    expect(lines.map(margin)).toEqual([[], ["skill: Java"], []]);
    expect(lines[2].parts[1].note).toBe(lines[1].notes[0]);
  });

  it("leaves an everyday word alone when the CV writes the skill with a capital letter", () => {
    const { lines } = markCv("I react quickly, and go far\nSkills: React, Go", [
      skill("React", "Skills: React, Go"),
      skill("Go", "Skills: React, Go"),
    ]);

    expect(lines.map(written)).toEqual(["I react quickly, and go far", "Skills: [React], [Go]"]);
  });

  it("finds the skills of a CV that has no capital letters", () => {
    const { lines } = markCv("skills: java, react", [skill("Java", "skills: java, react")]);

    expect(lines.map(written)).toEqual(["skills: [java], react"]);
  });

  it("marks a skill of one letter beside its name only, because one letter is too little to look for", () => {
    const { lines } = markCv("C'est moi, plan C\nLangages : C, Java", [skill("C", "Langages : C, Java")]);

    expect(lines.map(written)).toEqual(["C'est moi, plan C", "Langages : [C], Java"]);
  });

  it("leaves the words of a longer name to it", () => {
    const { lines } = markCv("Spring Boot jobs\nSpring, SQL", [
      skill("Spring", "Spring, SQL"),
      skill("Spring Boot", "Spring Boot jobs"),
    ]);

    expect(lines.map(written)).toEqual(["[Spring Boot] jobs", "[Spring], SQL"]);
    expect(lines.map(margin)).toEqual([["skill: Spring Boot"], ["skill: Spring"]]);
  });

  it("still marks a skill that is only there inside a longer name", () => {
    const { lines, unplaced } = markCv("Azure DevOps pipelines", [
      skill("Azure DevOps", "Azure DevOps pipelines"),
      skill("Azure", "Azure DevOps pipelines"),
    ]);

    expect(lines.map(written)).toEqual(["[Azure] [DevOps] pipelines"]);
    expect(margin(lines[0]).sort()).toEqual(["skill: Azure", "skill: Azure DevOps"]);
    expect(unplaced).toEqual([]);
  });

  it("finds a name with its version, and an ending such as the one of C++", () => {
    const { lines } = markCv("C++17, Java21 and C", [skill("C++", "C++17, Java21 and C"), skill("C", "C++17, Java21 and C")]);

    expect(lines.map(written)).toEqual(["[C++]17, Java21 and [C]"]);
  });

  it("marks the whole line when the name is cut in two by the PDF", () => {
    const { lines } = markCv("- Deployed on Kuber-\n  netes with Helm", [
      skill("Kubernetes", "Deployed on Kubernetes with Helm"),
    ]);

    expect(lines.map(written)).toEqual(["- [Deployed on Kuber-]", "  [netes with Helm]"]);
    expect(lines.map(margin)).toEqual([["skill: Kubernetes"], []]);
  });

  it("finds a quote that runs over a line break of the PDF", () => {
    const { lines } = markCv("- REST APIs, used by\r\n  forty garages, with Kafka", [
      skill("Kafka", "REST APIs, used by forty garages, with Kafka"),
    ]);

    expect(lines.map(written)).toEqual(["- REST APIs, used by", "  forty garages, with [Kafka]"]);
  });

  it("hands back a skill that is not in the text", () => {
    const { lines, unplaced } = markCv("Jane Doe", [skill("Erlang", "Ten years of Erlang"), skill("Java", " ")]);

    expect(lines.map(written)).toEqual(["Jane Doe"]);
    expect(unplaced.map(margin)).toEqual([["skill: Erlang"], ["skill: Java"]]);
  });

  it("keeps the spaces and the blank lines, because they are part of what an ATS gets", () => {
    const { lines } = markCv("Skills\n\n  Java,  Git\n\n\n", []);

    expect(lines.map(written)).toEqual(["Skills", "", "  Java,  Git"]);
  });
});

describe("linesWith", () => {
  const CV = "Jane Doe\r\n\r\n• Built the REST APIs of the order ser-\r\n  vice with Java\r\nJavaScript, TypeScript\r\n";

  it.each([
    ["one line", "JavaScript, TypeScript", [5]],
    ["a part of a line", "TypeScript", [5]],
    ["two lines, and a word cut at the end of the first one", "Built the REST APIs of the order service with Java", [3, 4]],
  ])("finds the line of a quote again: %s", (_, quote, lines) => {
    expect(linesWith(quote, CV)).toEqual(lines);
  });

  it.each([
    ["words that are not there", "Ten years of Erlang"],
    ["a part of a word", "Script, Type"],
    ["nothing to look for", " - "],
  ])("gives no line for %s", (_, quote) => {
    expect(linesWith(quote, CV)).toEqual([]);
  });

  it("goes past a part of a word to find the word itself", () => {
    expect(linesWith("Java", "JavaScript\nJava")).toEqual([2]);
  });
});

describe("says", () => {
  it.each([
    ["Built the APIs with JAVA 17", "Java 17", true],
    ["Développé en équipe", "developpe en equipe", true],
    ["Built with JavaScript", "Java", false],
    ["Java, then 17 people", "Java 17", false],
    ["Anything", "…", false],
  ])("%j has the words of %j: %s", (text, wanted, expected) => {
    expect(says(text, wanted)).toBe(expected);
  });
});
