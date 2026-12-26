import type { CvProfile } from "./api/cvService";
import type { ExtractedPosting, RequirementType } from "./api/postings";

/** What a mark means: the ad requires it, the ad counts it as a plus, or the CV shows this skill. */
export type Kind = "required" | "plus" | "skill";

/** What the margin says about the marks of one line. */
export interface Note {
  id: string;
  kind: Kind;
  /** The types of requirement ("technology") for an ad, the names of the skills for a CV. */
  labels: string[];
}

/** A piece of a line. It is marked when it has a note. */
export interface Part {
  text: string;
  note?: Note;
}

export interface Line {
  /** Its place in the document, from 1. */
  number: number;
  parts: Part[];
  notes: Note[];
}

export interface MarkedDocument {
  lines: Line[];
  /** Findings that are not word for word in the text. They are shown after it, never lost. */
  unplaced: Line[];
}

interface Word {
  text: string;
  start: number;
  end: number;
}

/** Characters of the document to mark, from start to end (not included). */
interface Finding {
  kind: Kind;
  label: string;
  start: number;
  end: number;
}

const TYPE_LABELS: Record<RequirementType, string> = {
  technology: "technology",
  knowledge: "knowledge",
  experience: "experience",
  degree: "qualification", // a degree or a certificate
  language: "language",
  authorization: "work permit",
};

/** Marks what an ad asks for. Without a posting, while the ad is being read, no line has a mark yet. */
export function markAd(adText: string, posting: ExtractedPosting | null): MarkedDocument {
  const text = cleanLineBreaks(adText);
  const words = splitWords(text);
  const requirements = [
    ...(posting?.mustHaves ?? []).map((requirement) => ({ ...requirement, kind: "required" as const })),
    ...(posting?.niceToHaves ?? []).map((requirement) => ({ ...requirement, kind: "plus" as const })),
  ].map(({ kind, type, text: quote }) => {
    const wanted = splitWords(quote);
    return { kind, label: TYPE_LABELS[type], quote, length: wanted.length, places: placesOf(wanted, words) };
  });

  // The API doesn't say where it read a requirement, and "Java" can be in the title, in the profile
  // and in the presentation of the team. What an ad asks for stands together, so take the place
  // nearest to a requirement that has only one.
  const sure = requirements.flatMap(({ places }) => (places.length === 1 ? places : []));
  const distance = (place: number) => Math.min(...sure.map((other) => Math.abs(other - place)));

  const findings: Finding[] = [];
  const unplaced: Line[] = [];
  for (const { kind, label, quote, length, places } of requirements) {
    if (places.length === 0) {
      unplaced.push(lineWithoutPlace(unplaced.length, quote, kind, label));
      continue;
    }
    const first = places.reduce((best, next) => (distance(next) <= distance(best) ? next : best));
    findings.push({ kind, label, start: words[first].start, end: words[first + length - 1].end });
  }

  return { lines: markLines(text, findings), unplaced };
}

/** Marks the words of a CV that prove each skill. */
export function markCv(cvText: string, skills: CvProfile["skills"]): MarkedDocument {
  const text = cleanLineBreaks(cvText);
  const words = splitWords(text);

  const findings: Finding[] = [];
  const unplaced: Line[] = [];
  for (const { name, quote } of skills) {
    const quoteWords = splitWords(quote);
    const [first] = placesOf(quoteWords, words);
    if (first === undefined) {
      unplaced.push(lineWithoutPlace(unplaced.length, quote, "skill", name));
      continue;
    }

    const quoted = words.slice(first, first + quoteWords.length);
    const nameWords = splitWords(name);
    const [nameAt] = placesOf(nameWords, quoted);
    // "AWS" can be proved by "Amazon Web Services": without the name, the whole quote is the proof.
    const proof = nameAt === undefined ? quoted : quoted.slice(nameAt, nameAt + nameWords.length);
    findings.push({ kind: "skill", label: name, start: proof[0].start, end: proof[proof.length - 1].end });
  }

  return { lines: markLines(text, findings), unplaced };
}

function cleanLineBreaks(text: string): string {
  return text.replace(/\r\n?/g, "\n").trimEnd();
}

/**
 * The words of a text and where they are, compared like the API does (PostingGrounding): letters and
 * digits, with the ending of C++ and C#. Case and accents don't count.
 */
function splitWords(text: string): Word[] {
  const word = /\p{L}[\p{L}\p{M}\p{N}]*(?:[+#]+(?![\p{L}\p{N}]))?|\p{N}+/gu;
  return Array.from(text.matchAll(word), (match) => ({
    // NFD writes "é" as "e" and an accent (\p{M}), which can then be removed.
    text: match[0].normalize("NFD").replace(/\p{M}+/gu, "").toLowerCase(),
    start: match.index,
    end: match.index + match[0].length,
  }));
}

/** Every place where the wanted words follow one another, as the index of the first one. */
function placesOf(wanted: Word[], words: Word[]): number[] {
  if (wanted.length === 0) return [];
  return words.flatMap((_, i) => (wanted.every((word, j) => words[i + j]?.text === word.text) ? [i] : []));
}

function lineWithoutPlace(index: number, quote: string, kind: Kind, label: string): Line {
  const note = { id: `unplaced-${index}`, kind, labels: [label] };
  return { number: index + 1, parts: [{ text: quote, note }], notes: [note] };
}

/** Cuts the text into lines, with one note for each line and kind, however many words are marked there. */
function markLines(text: string, findings: Finding[]): Line[] {
  const lines: Line[] = text.split("\n").map((_, index) => ({ number: index + 1, parts: [], notes: [] }));

  const inOrder = [...findings].sort((a, b) => a.start - b.start);
  const noteOf = new Map<Finding, Note>();
  for (const finding of inOrder) {
    const { number, notes } = lines[text.slice(0, finding.start).split("\n").length - 1];
    let note = notes.find(({ kind }) => kind === finding.kind);
    if (!note) {
      note = { id: `${number}-${finding.kind}`, kind: finding.kind, labels: [] };
      notes.push(note);
    }
    if (!note.labels.includes(finding.label)) note.labels.push(finding.label);
    noteOf.set(finding, note);
  }

  // The note of every marked character. The longest finding goes first: a short one inside it stays visible.
  const noteAt: (Note | undefined)[] = [];
  for (const finding of inOrder.sort((a, b) => b.end - b.start - (a.end - a.start))) {
    for (let i = finding.start; i < finding.end; i++) noteAt[i] = noteOf.get(finding);
  }

  let current = 0;
  for (let i = 0; i < text.length; i++) {
    if (text[i] === "\n") {
      current++;
      continue;
    }
    const { parts } = lines[current];
    const last = parts.at(-1);
    // A finding can run over a line break: a space goes on with a mark but never starts one.
    const note = text[i].trim() === "" && last?.note !== noteAt[i] ? undefined : noteAt[i];
    if (last && last.note === note) last.text += text[i];
    else parts.push({ text: text[i], note });
  }
  return lines;
}
