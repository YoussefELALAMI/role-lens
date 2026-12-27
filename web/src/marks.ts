import type { CvProfile } from "./api/cvService";
import type { ExtractedPosting, RequirementType } from "./api/postings";

/** What a mark means: the ad requires it, the ad counts it as a plus, or the CV shows this skill. */
export type Kind = "required" | "plus" | "skill";

/** What the margin says beside a line. */
export interface Note {
  id: string;
  kind: Kind;
  /** The types of requirement ("technology") for an ad, the name of the skill for a CV. */
  labels: string[];
}

/** A piece of a line. It is marked when it has a note, which can be beside another line. */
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

/** Characters of the document, from start to end (not included). */
interface Place {
  start: number;
  end: number;
}

interface Word extends Place {
  text: string;
  hasCapital: boolean;
}

/** Characters to mark, and the note that explains them. */
interface Finding extends Place {
  note: Note;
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
  ].map(({ kind, type, text: quote }) => ({
    kind,
    label: TYPE_LABELS[type],
    quote,
    places: placesOf(splitWords(quote), words),
  }));

  // The API doesn't say where it read a requirement, and "Java" can be in the title, in the profile
  // and in the presentation of the team. What an ad asks for stands together, so take the place
  // nearest to a requirement that has only one.
  const sure = requirements.flatMap(({ places }) => (places.length === 1 ? places : []));
  const distance = (place: Place) => Math.min(...sure.map((other) => Math.abs(other.start - place.start)));
  const nearest = (places: Place[]) =>
    places.reduce((best, next) => (distance(next) <= distance(best) ? next : best));

  const lines = emptyLines(text);
  const findings = requirements
    .filter(({ places }) => places.length > 0)
    .map(({ kind, label, places }) => ({ kind, label, ...nearest(places) }))
    .sort((a, b) => a.start - b.start)
    .map(({ kind, label, start, end }): Finding => {
      // One note for each line and kind, however many words are marked there.
      const { number, notes } = lines[lineAt(start, text)];
      let note = notes.find((other) => other.kind === kind);
      if (!note) {
        note = { id: `${number}-${kind}`, kind, labels: [] };
        notes.push(note);
      }
      if (!note.labels.includes(label)) note.labels.push(label);
      return { start, end, note };
    });

  return {
    lines: mark(text, lines, findings),
    unplaced: requirements
      .filter(({ places }) => places.length === 0)
      .map(({ quote, kind, label }, index) => lineWithoutPlace(index, quote, kind, label)),
  };
}

/** Marks the skills of a CV everywhere it names them. Their names are in the margin, once each. */
export function markCv(cvText: string, skills: CvProfile["skills"]): MarkedDocument {
  const text = cleanLineBreaks(cvText);
  const words = splitWords(text);
  const find = finderIn(text);

  const candidates = skills.map(({ name, quote }) => {
    const line = find(quote);
    const named = placesOfName(name, words);
    // A word cut at the end of a line isn't found: its line is then the best there is.
    const places = named.length > 0 || line === null ? named : [line];
    return { name, quote, places, isInItsLine: (place: Place) => line !== null && isInside(place, line) };
  });
  const everywhere = candidates.flatMap(({ places }) => places);

  const placed = candidates.flatMap(({ name, places, isInItsLine }) => {
    // The Spring of "Spring Boot" is another skill, unless Spring is nowhere else.
    const alone = places.filter(
      (place) => !everywhere.some((other) => isInside(place, other) && !isInside(other, place)),
    );
    const own = alone.length > 0 ? alone : places;
    if (own.length === 0) return [];
    const home = own.find(isInItsLine) ?? own[0];
    // One letter is too little to look for elsewhere: "C'est" isn't C.
    return [{ name, home, places: name.length === 1 ? [home] : own }];
  });

  const lines = emptyLines(text);
  const findings = placed
    .sort((a, b) => a.home.start - b.home.start)
    .flatMap(({ name, home, places }, index): Finding[] => {
      const note: Note = { id: `skill-${index}`, kind: "skill", labels: [name] };
      lines[lineAt(home.start, text)].notes.push(note);
      return places.map((place) => ({ ...place, note }));
    });

  return {
    lines: mark(text, lines, findings),
    unplaced: candidates
      .filter(({ places }) => places.length === 0)
      .map(({ name, quote }, index) => lineWithoutPlace(index, quote, "skill", name)),
  };
}

/** The numbers of the lines that hold a quote of the CV, or none when it isn't there. */
export function linesWith(quote: string, cvText: string): number[] {
  const text = cleanLineBreaks(cvText);
  const place = finderIn(text)(quote);
  if (!place) return [];
  const first = lineAt(place.start, text);
  const last = lineAt(place.end, text);
  return Array.from({ length: last - first + 1 }, (_, index) => first + index + 1);
}

/** Whether a text has these words, one after the other. */
export function says(text: string, wanted: string): boolean {
  return placesOf(splitWords(wanted), splitWords(text)).length > 0;
}

function cleanLineBreaks(text: string): string {
  return text.replace(/\r\n?/g, "\n").trimEnd();
}

/**
 * The words of a text and where they are, cut like the API does (Words): letters and digits, with
 * the ending of C++ and C#, and "C++17" is "C++" and "17". Case and accents don't count.
 */
function splitWords(text: string): Word[] {
  const word = /\p{L}[\p{L}\p{M}]*[+#]+(?![\p{L}+#])|\p{L}[\p{L}\p{M}\p{N}]*|\p{N}+/gu;
  return Array.from(text.matchAll(word), (match) => ({
    // NFD writes "é" as "e" and an accent (\p{M}), which can then be removed.
    text: match[0].normalize("NFD").replace(/\p{M}+/gu, "").toLowerCase(),
    hasCapital: /\p{Lu}/u.test(match[0]),
    start: match.index,
    end: match.index + match[0].length,
  }));
}

/** Every place where the wanted words follow one another. */
function placesOf(wanted: Word[], words: Word[], isSame = isSameWord): Place[] {
  if (wanted.length === 0) return [];
  return words.flatMap(({ start }, i) =>
    wanted.every((word, j) => words[i + j] && isSame(word, words[i + j]))
      ? [{ start, end: words[i + wanted.length - 1].end }]
      : [],
  );
}

function isSameWord(wanted: Word, word: Word): boolean {
  return wanted.text === word.text;
}

/** "React" isn't the "react" of "react quickly", unless the CV never writes it with a capital letter. */
function placesOfName(name: string, words: Word[]): Place[] {
  const wanted = splitWords(name);
  const asWritten = placesOf(wanted, words, (a, b) => isSameWord(a, b) && (!a.hasCapital || b.hasCapital));
  return asWritten.length > 0 ? asWritten : placesOf(wanted, words);
}

/**
 * Finds a quote by its letters and digits only: the API takes away the bullets, joins the words cut at the
 * end of a line, and puts two lines together.
 */
function finderIn(text: string): (quote: string) => Place | null {
  const letters: string[] = [];
  /** For each letter, where it is in the text. */
  const places: number[] = [];
  for (let i = 0; i < text.length; i++) {
    for (const letter of lettersOf(text[i])) {
      letters.push(letter);
      places.push(i);
    }
  }
  const all = letters.join("");

  return (quote) => {
    const wanted = lettersOf(quote);
    if (wanted === "") return null;
    for (let at = all.indexOf(wanted); at !== -1; at = all.indexOf(wanted, at + 1)) {
      const start = places[at];
      const end = places[at + wanted.length - 1] + 1;
      // Whole words only: "Java" isn't in "JavaScript".
      if (!lettersOf(text[start - 1] ?? "") && !lettersOf(text[end] ?? "")) return { start, end };
    }
    return null;
  };
}

function lettersOf(text: string): string {
  return text.normalize("NFKD").toLowerCase().replace(/[^\p{L}\p{N}]+/gu, "");
}

function isInside(place: Place, other: Place): boolean {
  return other.start <= place.start && place.end <= other.end;
}

/** The index of the line where a character is. */
function lineAt(index: number, text: string): number {
  return text.slice(0, index).split("\n").length - 1;
}

function emptyLines(text: string): Line[] {
  return text.split("\n").map((_, index) => ({ number: index + 1, parts: [], notes: [] }));
}

function lineWithoutPlace(index: number, quote: string, kind: Kind, label: string): Line {
  const note = { id: `unplaced-${index}`, kind, labels: [label] };
  return { number: index + 1, parts: [{ text: quote, note }], notes: [note] };
}

/** Fills the lines with their text, cut where a mark starts and ends. */
function mark(text: string, lines: Line[], findings: Finding[]): Line[] {
  // The note of every marked character. The longest finding goes first: a short one inside it stays visible.
  const noteAt: (Note | undefined)[] = [];
  for (const { start, end, note } of [...findings].sort((a, b) => b.end - b.start - (a.end - a.start))) {
    for (let i = start; i < end; i++) noteAt[i] = note;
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
