import type { CvProfile } from "./api/cvService";

/** "1 skill", "52 skills". */
export function count(n: number, noun: string): string {
  return `${n} ${noun}${n === 1 ? "" : "s"}`;
}

/** What was found in a CV, in a few words. */
export function skillsLabel(profile: CvProfile | null): string {
  if (profile === null) return "The skills could not be read this time. Upload the CV again to retry.";
  if (profile.skills.length === 0) return "No skill found.";
  return `${count(profile.skills.length, "skill")} found`;
}
